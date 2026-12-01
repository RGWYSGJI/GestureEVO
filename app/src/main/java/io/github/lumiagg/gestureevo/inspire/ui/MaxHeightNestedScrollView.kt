package io.github.lumiagg.gestureevo.inspire.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import androidx.core.widget.NestedScrollView

/**
 * A [NestedScrollView] that wraps its content up to a maximum height.
 *
 * The screen-content token list must shrink to the text height, so the search
 * engines stay directly below it, but a long OCR result must not push the whole
 * content sheet off screen.
 */
class MaxHeightNestedScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : NestedScrollView(context, attrs, defStyleAttr) {

    var maxHeight: Int = Int.MAX_VALUE
        set(value) {
            val normalized = value.coerceAtLeast(0)
            if (field != normalized) {
                field = normalized
                requestLayout()
            }
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val child = getChildAt(0)
        if (child == null || maxHeight == Int.MAX_VALUE) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }

        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        child.measure(
            MeasureSpec.makeMeasureSpec(widthSize, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )

        val margins = (child.layoutParams as? ViewGroup.MarginLayoutParams)
            ?.let { it.topMargin + it.bottomMargin }
            ?: 0
        val desiredHeight = child.measuredHeight + margins + paddingTop + paddingBottom
        val measuredHeight = desiredHeight.coerceAtMost(maxHeight)

        super.onMeasure(
            widthMeasureSpec,
            MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
        )
    }
}
