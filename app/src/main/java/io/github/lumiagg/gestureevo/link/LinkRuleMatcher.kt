package io.github.lumiagg.gestureevo.link

import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Pure rule matching: exemption checks, domain/sub-domain comparison and rule selection.
 *
 * Kept free of Android and network dependencies so the decision whether a link is intercepted
 * can be exercised by unit tests. [LinkDispatcher] only orchestrates the routing pipeline.
 */
object LinkRuleMatcher {

    private val cachedPatterns = ConcurrentHashMap<String, Regex>()

    fun matchRule(url: String, rule: LinkDispatchRule): Boolean {
        if (rule.pattern.isBlank()) return false
        return when (rule.matchType) {
            LinkMatchType.REGEX -> compile(rule.pattern)?.containsMatchIn(url) ?: false
            LinkMatchType.EXACT -> url.equals(rule.pattern, ignoreCase = true)
            LinkMatchType.CONTAINS -> matchesContains(url, rule.pattern)
        }
    }

    /**
     * A domain-shaped pattern is compared against the host so "example.com" does not match
     * "notexample.com". Anything else falls back to a plain substring search, which keeps
     * patterns like "share?id=" usable.
     */
    private fun matchesContains(url: String, pattern: String): Boolean {
        val trimmed = pattern.trim()
        if (looksLikeDomain(trimmed)) {
            val host = runCatching { URL(url).host }.getOrNull() ?: return false
            return host.equals(trimmed, ignoreCase = true) ||
                host.endsWith(".$trimmed", ignoreCase = true)
        }
        return url.contains(trimmed, ignoreCase = true)
    }

    private fun looksLikeDomain(value: String): Boolean =
        DOMAIN_SHAPE.containsMatchIn(value) && !value.contains('/') && !value.contains(' ')

    fun isExempt(url: String, sourcePackage: String, exempts: List<LinkExemptDomain>): String? {
        val host = runCatching { URL(url).host?.lowercase() }.getOrNull() ?: return null
        return exempts.firstOrNull { exempt ->
            if (!exempt.isEnabled || exempt.domain.isBlank()) return@firstOrNull false
            if (exempt.sourcePackage.isNotEmpty() &&
                !exempt.sourcePackage.equals(sourcePackage, ignoreCase = true)
            ) {
                return@firstOrNull false
            }
            val domain = exempt.domain.lowercase()
            host == domain || host.endsWith(".$domain")
        }?.domain
    }

    /**
     * Picks the first enabled rule whose pattern matches. Rules are ordered by priority so a
     * user can put a specific host above a catch-all.
     */
    fun findRule(
        url: String,
        rules: List<LinkDispatchRule>,
    ): LinkDispatchRule? = rules
        .asSequence()
        .filter { it.isEnabled }
        .filter { rule ->
            // Rules without a target are pure short-link resolvers (e.g. t.cn): they only make
            // sense when they re-dispatch, so they participate in matching but never launch.
            if (rule.targetPackage.isBlank() &&
                !(rule.resolveShortLink && rule.resolveStrategy == LinkResolveStrategy.REDISPATCH)) {
                return@filter false
            }
            matchRule(url, rule)
        }
        .minByOrNull { it.priority }

    /**
     * Compiles once per pattern. An invalid pattern is cached as [INVALID_PATTERN] so a bad
     * rule is not recompiled for every link; ConcurrentHashMap forbids null values, which is
     * why the sentinel exists.
     */
    internal fun compile(pattern: String): Regex? =
        cachedPatterns.getOrPut(pattern) {
            runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }
                .getOrDefault(INVALID_PATTERN)
        }.takeIf { it !== INVALID_PATTERN }

    private val DOMAIN_SHAPE = Regex("^[A-Za-z0-9][A-Za-z0-9.-]*\\.[A-Za-z]{2,}$")
    private val INVALID_PATTERN = Regex("(?!)")
}
