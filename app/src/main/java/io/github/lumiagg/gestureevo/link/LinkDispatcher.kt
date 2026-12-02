package io.github.lumiagg.gestureevo.link

import android.content.Context
import io.github.lumiagg.gestureevo.utils.UrlDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Outcome of routing one link, so callers can decide whether to fall back to the browser. */
sealed class LinkDispatchResult {
    data class Routed(val rule: LinkDispatchRule, val url: String) : LinkDispatchResult()
    data class Exempted(val domain: String, val url: String) : LinkDispatchResult()
    data class SystemDefault(val url: String) : LinkDispatchResult()
    object NoRule : LinkDispatchResult()
    object Failed : LinkDispatchResult()
}

/**
 * Runs the routing pipeline: exemption check, rule match, short link resolution and template
 * rewrite. Launching is left to the caller.
 *
 * Matching, short link probing and template rendering live in [LinkRuleMatcher],
 * [ShortLinkResolver] and [LinkTemplateRenderer] so each concern stays independently testable;
 * this object only decides the order in which they run.
 */
object LinkDispatcher {

    /**
     * [sourceText] is the original text the link was taken from; rules with an extract pattern
     * use it to fill `{1}`..`{9}` capture groups.
     */
    suspend fun route(
        context: Context,
        rawUrl: String,
        sourcePackage: String = "",
        sourceText: String? = null,
        resolveShortLinks: Boolean = true,
    ): LinkDispatchResult = withContext(Dispatchers.IO) {
        val normalized = UrlDetector.normalizeForOpening(rawUrl) ?: rawUrl
        val rules = LinkRuleRepository.loadRules(context)
        val exempts = LinkRuleRepository.loadExemptDomains(context)

        if (resolveShortLinks) routeWithRules(normalized, rules, exempts, sourcePackage, sourceText)
        else routeWithRules(normalized, rules, exempts, sourcePackage, sourceText, resolver = { null })
    }

    internal suspend fun routeWithRules(
        url: String,
        rules: List<LinkDispatchRule>,
        exempts: List<LinkExemptDomain> = emptyList(),
        sourcePackage: String = "",
        sourceText: String? = null,
        resolver: suspend (String) -> String? = { ShortLinkResolver.resolveShortLink(it) }
    ): LinkDispatchResult {
        var target = url
        val visited = mutableSetOf<String>()
        repeat(ShortLinkResolver.MAX_REDIRECTS + 1) {
            if (!visited.add(target)) return LinkDispatchResult.Failed
            coroutineContext.ensureActive()
            LinkRuleMatcher.isExempt(target, sourcePackage, exempts)?.let {
                return LinkDispatchResult.Exempted(it, target)
            }
            val rule = LinkRuleMatcher.findRule(target, rules)
                ?: return if (target == url) LinkDispatchResult.NoRule else
                    LinkDispatchResult.SystemDefault(target)
            if (rule.resolveShortLink && rule.resolveStrategy != LinkResolveStrategy.NONE) {
                val resolved = resolver(target)
                if (resolved != null && resolved != target && rule.resolveStrategy == LinkResolveStrategy.REDISPATCH) {
                    target = resolved
                    return@repeat
                }
                target = resolved ?: target
            }
            if (rule.targetPackage.isBlank()) return LinkDispatchResult.SystemDefault(target)
            // Use source text when available, otherwise take captures from the URL.
            val groups = rule.extractPattern?.let { pattern ->
                val regex = LinkRuleMatcher.compile(pattern)
                val match = sourceText?.let { regex?.find(it) } ?: regex?.find(target)
                match?.groupValues?.drop(1)
            }.orEmpty()
            val finalUrl = LinkTemplateRenderer.applyTemplate(target, rule, groups)
            return if (finalUrl.isBlank()) LinkDispatchResult.Failed else
                LinkDispatchResult.Routed(rule, finalUrl)
        }
        return LinkDispatchResult.Failed
    }
}
