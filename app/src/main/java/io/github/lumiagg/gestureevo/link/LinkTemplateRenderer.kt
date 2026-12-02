package io.github.lumiagg.gestureevo.link

import android.util.Base64
import java.net.URLDecoder

/**
 * Applies a rule's launch template. Two placeholder families are supported:
 *
 * - `$1..$9` — regex capture groups from the rule pattern (local style).
 * - `{url}`, `{1}`..`{9}` — the LinkGo style, where groups come from the rule's
 *   extract pattern applied to the source text.
 *
 * LinkGo transform suffixes are honoured: `{1_url_dec}`, `{url_b64_enc}`,
 * `{1_url_dec_b64_dec}`.
 */
object LinkTemplateRenderer {

    fun applyTemplate(
        url: String,
        rule: LinkDispatchRule,
        extractGroups: List<String> = emptyList()
    ): String {
        val template = rule.template?.takeIf { it.isNotBlank() } ?: return url
        val captureMatch = if (rule.matchType == LinkMatchType.REGEX && BACK_REFERENCE.containsMatchIn(template)) {
            val regex = LinkRuleMatcher.compile(rule.pattern) ?: return url
            regex.find(url) ?: return url
        } else null
        // Replace once so captured values containing placeholder syntax remain literal.
        return TEMPLATE_PLACEHOLDER.replace(template) { match ->
            val backReference = match.groupValues[1]
            if (backReference.isNotEmpty()) {
                return@replace captureMatch?.groupValues?.getOrNull(backReference.toInt()) ?: match.value
            }
            val key = match.groupValues[2]
            val raw = if (key == "url") url else
                key.toIntOrNull()?.takeIf { it > 0 }?.let { extractGroups.getOrNull(it - 1) } ?: return@replace ""
            applyTransform(raw, match.groupValues[3].ifEmpty { null })
        }
    }

    private fun applyTransform(value: String, transform: String?): String = when (transform) {
        "url_dec" -> runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        "b64_enc" -> Base64.encodeToString(value.toByteArray(), Base64.NO_WRAP)
        "b64_dec" -> runCatching {
            String(Base64.decode(value, Base64.DEFAULT))
        }.getOrDefault(value)

        "url_dec_b64_dec" -> runCatching {
            val decoded = URLDecoder.decode(value, "UTF-8")
            String(Base64.decode(decoded, Base64.DEFAULT))
        }.getOrDefault(value)

        else -> value
    }

    private val BACK_REFERENCE = Regex("""\$(\d)""")
    private val TEMPLATE_PLACEHOLDER =
        Regex("""\$(\d)|\{(url|\d+)(?:_(url_dec|b64_enc|b64_dec|url_dec_b64_dec))?\}""")
}
