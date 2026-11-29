package io.github.lumiagg.gestureevo.utils

/**
 * Search-index helpers for the double-key and T9 pinyin columns.
 *
 * The database keeps these derived columns because existing queries still use
 * them, even though the keyboard overlay itself has been removed.
 */
internal fun fullKeyToDoubleKey(pinyin: String): String =
    pinyin.mapCharacters { char ->
        when (char) {
            'q', 'w' -> 'q'
            'e', 'r' -> 'e'
            't', 'y' -> 't'
            'u', 'i' -> 'u'
            'o', 'p' -> 'o'
            'a', 's' -> 'a'
            'd', 'f' -> 'd'
            'g', 'h' -> 'g'
            'j', 'k' -> 'j'
            'z', 'x' -> 'z'
            'c', 'v' -> 'c'
            'b', 'n' -> 'b'
            else -> char
        }
    }

internal fun fullKeyToT9(pinyin: String): String =
    pinyin.mapCharacters { char ->
        when (char) {
            'a', 'b', 'c' -> '2'
            'd', 'e', 'f' -> '3'
            'g', 'h', 'i' -> '4'
            'j', 'k', 'l' -> '5'
            'm', 'n', 'o' -> '6'
            'p', 'q', 'r', 's' -> '7'
            't', 'u', 'v' -> '8'
            'w', 'x', 'y', 'z' -> '9'
            else -> char
        }
    }

private inline fun String.mapCharacters(transform: (Char) -> Char): String =
    buildString(length) {
        this@mapCharacters.forEach { append(transform(it)) }
    }
