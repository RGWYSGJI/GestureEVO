package io.github.lumiagg.gestureevo.settings

/**
 * Single source of truth for touchpad wheel tuning ranges, defaults and steps.
 */
internal object MouseWheelTuning {
    const val DEAD_ZONE_MIN = 0
    const val DEAD_ZONE_MAX = 20
    const val DEAD_ZONE_DEFAULT = 2
    const val DEAD_ZONE_STEP = 1f

    const val STEP_DISTANCE_MIN = 6
    const val STEP_DISTANCE_MAX = 24
    const val STEP_DISTANCE_DEFAULT = 12
    const val STEP_DISTANCE_STEP = 1f

    const val SWIPE_DURATION_MIN = 40
    const val SWIPE_DURATION_MAX = 200
    const val SWIPE_DURATION_DEFAULT = 60
    const val SWIPE_DURATION_STEP = 5f
}

internal data class MouseWheelTuningValues(
    val deadZonePercent: Int = MouseWheelTuning.DEAD_ZONE_DEFAULT,
    val stepDistanceDp: Int = MouseWheelTuning.STEP_DISTANCE_DEFAULT,
    val swipeDurationMs: Int = MouseWheelTuning.SWIPE_DURATION_DEFAULT,
)
