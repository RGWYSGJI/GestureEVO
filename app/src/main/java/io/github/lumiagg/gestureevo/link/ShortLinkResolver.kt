package io.github.lumiagg.gestureevo.link

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Resolves short links by following HEAD redirects.
 *
 * Network access only happens for rules that opt in. Anything that fails, loops or exceeds the
 * hop limit leaves the original URL in place, so callers can always fall back safely.
 */
object ShortLinkResolver {
    private const val TAG = "ShortLinkResolver"

    private val resolvedShortLinks = ConcurrentHashMap<String, String>()

    /** Short links do not change, so a small in-memory cache avoids repeat round trips. */
    private const val SHORT_LINK_CACHE_LIMIT = 64

    internal const val MAX_REDIRECTS = 5
    private const val NETWORK_TIMEOUT_MS = 5_000

    suspend fun resolveShortLink(url: String): String? = withContext(Dispatchers.IO) {
        resolvedShortLinks[url]?.let { return@withContext it }
        val current = followRedirects(url) { headRedirect(it) }
        if (current != null) {
            if (resolvedShortLinks.size >= SHORT_LINK_CACHE_LIMIT) resolvedShortLinks.clear()
            resolvedShortLinks[url] = current
        }
        current
    }

    /** A null probe means failure; an unchanged URL means a successful terminal response. */
    internal suspend fun followRedirects(url: String, probe: (String) -> String?): String? {
        var current = url
        val visited = mutableSetOf(url)
        repeat(MAX_REDIRECTS + 1) { hop ->
            coroutineContext.ensureActive()
            val next = probe(current) ?: return null
            if (next == current) return current.takeIf { it != url }
            if (hop == MAX_REDIRECTS || !visited.add(next)) return null
            current = next
        }
        return null
    }

    internal fun headRedirect(url: String): String? {
        val connection = runCatching {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                instanceFollowRedirects = false
                connectTimeout = NETWORK_TIMEOUT_MS
                readTimeout = NETWORK_TIMEOUT_MS
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }
        }.getOrNull() ?: return null

        return try {
            val code = connection.responseCode
            when (code) {
                301, 302, 303, 307, 308 -> connection.getHeaderField("Location")
                    ?.let { URL(URL(url), it).takeIf { next -> next.protocol in listOf("http", "https") }?.toString() }
                in 200..299 -> url
                else -> null
            }
        } catch (error: Exception) {
            Log.w(TAG, "Short link probe failed", error)
            null
        } finally {
            connection.disconnect()
        }
    }
}
