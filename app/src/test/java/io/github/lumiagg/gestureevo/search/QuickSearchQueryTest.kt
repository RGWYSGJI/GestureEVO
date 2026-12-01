package io.github.lumiagg.gestureevo.search

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSearchQueryTest {
    @Test fun joinsPinyinSyllablesSeparatedByApostrophes() {
        assertEquals("xian", normalizeQuickSearchQuery(" xi'an "))
        assertEquals("changan", normalizeQuickSearchQuery("chang''an'"))
    }

    @Test fun leavesOtherSeparatorsAndPunctuationInPlace() {
        assertEquals("xi an-test", normalizeQuickSearchQuery("xi an-test"))
    }

    @Test fun separatorsAloneProduceAnEmptyLookup() {
        assertEquals("", normalizeQuickSearchQuery("' '"))
    }

    @Test fun limitsDatabaseSearchPatternLength() {
        val longQuery = "a".repeat(MAX_SEARCH_QUERY_LENGTH + 50)
        assertEquals(MAX_SEARCH_QUERY_LENGTH, limitSearchQuery(longQuery).length)
        assertEquals(MAX_SEARCH_QUERY_LENGTH, normalizeQuickSearchQuery(longQuery).length)
    }
}
