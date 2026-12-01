package io.github.lumiagg.gestureevo.utils.icon

import android.graphics.drawable.Drawable
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.gesture.ui.RoundImageTextView
import io.github.lumiagg.gestureevo.utils.dp2px
import io.github.lumiagg.gestureevo.utils.ioResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Preserve the view's shape policy: global for lists, local configuration for wheels. */
internal fun RoundImageTextView.setAppIcon(icon: Drawable?, placeholder: Int = R.drawable.baseline_image_24) {
    if (icon == null) setImageWithBackplate(placeholder, iconInset = 6.dp2px.toInt())
    else setImage(icon) // setImage clears tint and respects the view's existing shape policy.
}

private data class IconBindingState(val key: String, val job: Job?)

/** Cancel stale row loads; IconHelper owns the shared icon cache. */
internal fun RoundImageTextView.bindAppIcon(scope: CoroutineScope, packageName: String, iconPath: String = "") {
    val key = "$packageName|$iconPath"
    val state = getTag(R.id.app_icon_binding_job) as? IconBindingState
    state?.job?.cancel()

    if (state?.key == key && drawable != null) return

    setTag(R.id.app_icon_binding_job, IconBindingState(key, null))
    if (packageName.isBlank()) {
        setImageWithBackplate(R.drawable.baseline_image_24, iconInset = 0)
        return
    }

    // Keep the placeholder and the real icon at the same visual size.
    setImageWithBackplate(R.drawable.baseline_image_24, iconInset = 0)
    val job = scope.launch(Dispatchers.Main.immediate) {
        val icon = ioResult { IconHelper.getIconDrawable(context, packageName, iconPath) }.getOrNull()
        if (icon != null && (getTag(R.id.app_icon_binding_job) as? IconBindingState)?.key == key) {
            setAppIcon(icon)
        }
    }
    if ((getTag(R.id.app_icon_binding_job) as? IconBindingState)?.key == key) {
        setTag(R.id.app_icon_binding_job, IconBindingState(key, job))
    }
}
