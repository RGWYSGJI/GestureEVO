package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import io.github.lumiagg.gestureevo.databinding.PinFloatingViewBinding
import io.github.lumiagg.gestureevo.floating.BaseFloatingWindow
import io.github.lumiagg.gestureevo.pin.PinDragSend
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs

/** Single quick-note overlay backed by an accessibility overlay window. */
class QuickNoteFloatingWindow(
    private val appContext: Context,
    scope: CoroutineScope,
    private val onMoved: (Int, Int) -> Unit,
    private val onClosed: () -> Unit,
) : BaseFloatingWindow(appContext, scope, TAG) {

    private var card: MaterialCardView? = null
    private var params: WindowManager.LayoutParams? = null
    private var content: TextView? = null
    private val screenWidth = appContext.resources.displayMetrics.widthPixels
    private val screenHeight = appContext.resources.displayMetrics.heightPixels

    fun show(note: QuickNoteStore.Note) {
        val existing = card
        if (existing != null) {
            content?.text = note.text
            params?.let {
                it.x = note.x
                it.y = note.y
                updateViewLayoutSafely(existing, it)
            }
            return
        }
        val view = buildCard(note)
        val hasPosition = note.x != 0 || note.y != 0
        val initialX = if (hasPosition) note.x else 24.dp(appContext)
        val initialY = if (hasPosition) note.y else 160.dp(appContext)
        val layoutParams = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                width = (280f.dp(appContext)).toInt(),
                height = WindowManager.LayoutParams.WRAP_CONTENT,
                gravity = Gravity.TOP or Gravity.START,
                format = PixelFormat.TRANSLUCENT,
                x = initialX,
                y = initialY,
                title = "QuickNote",
            )
        }
        card = view
        params = layoutParams
        addViewSafely(view, layoutParams)
    }

    fun hide() {
        card?.let { detachViewSafely(it) }
        card = null
        params = null
        content = null
    }

    private fun buildCard(note: QuickNoteStore.Note): MaterialCardView {
        val cardBinding = PinFloatingViewBinding.inflate(LayoutInflater.from(appContext))
        cardBinding.imageView.visibility = View.GONE
        cardBinding.textView.apply {
            visibility = View.VISIBLE
            text = note.text
            setTextColor(DynamicColorUtils.onSurfaceColor)
        }
        content = cardBinding.textView
        return cardBinding.root.apply {
            setCardBackgroundColor(DynamicColorUtils.surfaceContainerHighColor)
            setOnTouchListener(DragHandler())
        }
    }

    private inner class DragHandler : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downRawX = 0f
        private var downRawY = 0f
        private var longPressFired = false
        private val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop

        private fun isOverDeleteTarget(rawX: Float, rawY: Float): Boolean =
            rawY >= screenHeight - 72.dp(appContext) &&
                abs(rawX - screenWidth / 2f) <= 90.dp(appContext)

        private val startTextDrag = Runnable {
            val text = content?.text?.toString()?.trim().orEmpty()
            val target = card
            if (text.isEmpty() || target == null || !target.isAttachedToWindow) return@Runnable
            longPressFired = true
            PinDragSend.start(target, PinDragSend.clipForText(text))
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    longPressFired = false
                    params?.let {
                        startX = it.x
                        startY = it.y
                    }
                    v.postDelayed(startTextDrag, LONG_PRESS_DRAG_MS)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (longPressFired) return true
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (dx * dx + dy * dy > touchSlop * touchSlop) {
                        v.removeCallbacks(startTextDrag)
                    }
                    val p = params ?: return true
                    p.x = (startX + dx).toInt()
                    p.y = (startY + dy).toInt()
                    updateViewLayoutSafely(v, p)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(startTextDrag)
                    if (!longPressFired && event.actionMasked == MotionEvent.ACTION_UP &&
                        isOverDeleteTarget(event.rawX, event.rawY)
                    ) {
                        hide()
                        onClosed()
                        return true
                    }
                    if (!longPressFired) {
                        val p = params ?: return true
                        startX = p.x
                        startY = p.y
                        onMoved(p.x, p.y)
                    }
                    longPressFired = false
                    return true
                }
            }
            return false
        }
    }

    companion object {
        private const val TAG = "QuickNote"
        private const val LONG_PRESS_DRAG_MS = 500L
    }
}

private fun Float.dp(appContext: Context): Int =
    (this * appContext.resources.displayMetrics.density + 0.5f).toInt()

private fun Int.dp(appContext: Context): Int = toFloat().dp(appContext)
