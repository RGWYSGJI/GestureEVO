package io.github.lumiagg.gestureevo.search

internal const val MAX_SEARCH_QUERY_LENGTH = 200

internal fun limitSearchQuery(query: String): String =
    query.trim().take(MAX_SEARCH_QUERY_LENGTH)

internal fun normalizeQuickSearchQuery(query: String): String =
    limitSearchQuery(query.replace("'", ""))
