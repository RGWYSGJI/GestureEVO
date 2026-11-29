package io.github.lumiagg.gestureevo.sideappindex

import android.os.Build
import androidx.datastore.preferences.core.Preferences
import io.github.lumiagg.gestureevo.utils.readKey

internal data class SideAppIndexAppearance(
    val backgroundBlur: Boolean = false,
    val cardBlur: Boolean = false,
    val letterBackgroundAlpha: Int = 100,
    val railBackgroundAlpha: Int = 100,
) {
    companion object {
        const val BACKGROUND_BLUR = "key_side_app_index_background_blur"
        const val CARD_BLUR = "key_side_app_index_card_background_blur"
        const val LETTER_BACKGROUND_ALPHA = "key_side_app_index_letter_background_alpha"
        const val RAIL_BACKGROUND_ALPHA = "key_side_app_index_rail_background_alpha"

        fun from(
            preferences: Preferences,
            blurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
        ): SideAppIndexAppearance =
            SideAppIndexAppearance(
                backgroundBlur = blurSupported && preferences.readKey(BACKGROUND_BLUR, false),
                cardBlur = blurSupported && preferences.readKey(CARD_BLUR, false),
                letterBackgroundAlpha = preferences.readKey(LETTER_BACKGROUND_ALPHA, 100).coerceIn(0, 100),
                railBackgroundAlpha = preferences.readKey(RAIL_BACKGROUND_ALPHA, 100).coerceIn(0, 100),
            )
    }
}
