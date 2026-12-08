package io.github.lumiagg.gestureevo.pin

import io.github.lumiagg.gestureevo.utils.PinyinUtils
import java.util.Locale

/**
 * Immutable, pre-computed search index for one pin.
 *
 * The index is built off the main thread when the pin list is (re)loaded, so a
 * keystroke only performs a few cheap substring checks instead of converting
 * pinyin for every item on every character.
 */
internal class PinSearchIndex(
    private val text: String,
    private val pinyin: String,
    private val initials: String,
    private val pinyinEnabled: Boolean = true,
) {

    /**
     * Relevance of [query] for this pin; `0` means no match.
     * Larger values rank first.
     */
    fun score(query: String): Int = when {
        query.isEmpty() -> 0
        text.startsWith(query) -> SCORE_TEXT_PREFIX
        text.contains(query) -> SCORE_TEXT_CONTAINS
        pinyinEnabled && pinyin.startsWith(query) -> SCORE_PINYIN_PREFIX
        pinyinEnabled && pinyin.contains(query) -> SCORE_PINYIN_CONTAINS
        query.length >= MIN_INITIALS_LENGTH && initials.startsWith(query) ->
            SCORE_INITIALS_PREFIX
        else -> 0
    }

    companion object {
        private const val SCORE_TEXT_PREFIX = 4
        private const val SCORE_TEXT_CONTAINS = 3
        private const val SCORE_PINYIN_PREFIX = 2
        private const val SCORE_PINYIN_CONTAINS = 1
        private const val SCORE_INITIALS_PREFIX = 1

        /** Long pins are truncated to keep indexing cheap. */
        private const val MAX_INDEX_CHARS = 200

        /** Single-letter initials match almost everything, so require two. */
        private const val MIN_INITIALS_LENGTH = 2

        fun from(item: PinPoolItem): PinSearchIndex? {
            val raw = item.text?.take(MAX_INDEX_CHARS)
            if (raw.isNullOrBlank()) return null
            return PinSearchIndex(
                text = raw.lowercase(Locale.ROOT),
                pinyin = PinyinUtils.getPinyinParse(raw),
                initials = PinyinUtils.getPinyinFP(raw),
                pinyinEnabled = PinyinUtils.isChinese(raw),
            )
        }

        fun normalizeQuery(query: String): String = query.trim().lowercase(Locale.ROOT)
    }
}
