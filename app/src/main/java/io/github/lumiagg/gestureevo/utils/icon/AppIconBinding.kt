package io.github.lumiagg.gestureevo.utils.icon

import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.gesture.ui.RoundImageTextView
import io.github.lumiagg.gestureevo.utils.dp2px
import io.github.lumiagg.gestureevo.utils.ioResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Preserve the view's shape policy: global for lists, local configuration for wheels. */
internal fun RoundImageTextView.setAppIcon(
    icon: Drawable?,
    placeholder: Int = R.drawable.baseline_image_24,
    contentInset: Int = 0,
    placeholderInset: Int? = null,
) {
    if (icon == null) {
        val inset = placeholderInset ?: contentInset.takeIf { it > 0 } ?: 6.dp2px.toInt()
        setImageWithBackplate(placeholder, iconInset = inset)
    } else {
        val drawable = if (contentInset > 0) {
            InsetDrawable(icon, contentInset, contentInset, contentInset, contentInset)
        } else {
            icon
        }
        setImage(drawable) // setImage clears tint and respects the view's existing shape policy.
    }
}

/** Cancel stale row loads; IconHelper owns the shared icon cache. */
internal fun RoundImageTextView.bindAppIcon(
    scope: CoroutineScope,
    packageName: String,
    iconPath: String = "",
    contentInset: Int = 0,
    placeholderInset: Int? = null,
) {
    (getTag(R.id.app_icon_binding_job) as? Job)?.cancel()
    setAppIcon(null, contentInset = contentInset, placeholderInset = placeholderInset)
    if (packageName.isBlank()) { setTag(R.id.app_icon_binding_job, null); return }
    val job = scope.launch(Dispatchers.Main.immediate) {
        val icon = ioResult { IconHelper.getIconDrawable(context, packageName, iconPath) }.getOrNull()
        if (icon != null) setAppIcon(icon, contentInset = contentInset)
    }
    setTag(R.id.app_icon_binding_job, job)
}
