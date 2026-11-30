package io.github.lumiagg.gestureevo.utils

/**
 * A user-named custom color scheme.
 *
 * [seedColor] is always stored opaque; Material generates the rest of the palette from it.
 */
data class SavedCustomColorScheme(
    val id: String,
    val name: String,
    val seedColor: Int,
)

data class SaveCustomColorSchemeResult(
    val scheme: SavedCustomColorScheme,
    val overwritten: Boolean,
)
