package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import io.github.lumiagg.gestureevo.floating.BaseFloatingWindow
import io.github.lumiagg.gestureevo.pin.PinDragSend
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import kotlinx.coroutines.CoroutineScope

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
        val card = MaterialCardView(appContext).apply {
            radius = 16f.dp(appContext).toFloat()
            cardElevation = 6f.dp(appContext).toFloat()
            setCardBackgroundColor(DynamicColorUtils.surfaceContainerHighColor)
        }
        val root = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12.dp(appContext), 8.dp(appContext), 12.dp(appContext), 12.dp(appContext))
        }
        val header = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(appContext).apply {
            text = appContext.getString(io.github.lumiagg.gestureevo.R.string.quick_note_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(DynamicColorUtils.onSurfaceVariantColor)
        }
        val close = ImageButton(appContext).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            background = null
            contentDescription = appContext.getString(io.github.lumiagg.gestureevo.R.string.quick_note_close)
            setOnClickListener {
                hide()
                onClosed()
            }
        }
        header.addView(title, LinearLayout.LayoutParams(0, 48.dp(appContext), 1f))
        header.addView(close, LinearLayout.LayoutParams(48.dp(appContext), 48.dp(appContext)))
        content = TextView(appContext).apply {
            text = note.text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(DynamicColorUtils.onSurfaceColor)
            setPadding(0, 4.dp(appContext), 0, 4.dp(appContext))
        }
        root.addView(header)
        root.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(root)
        card.setOnTouchListener(DragHandler())
        return card
    }

    private inner class DragHandler : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downRawX = 0f
        private var downRawY = 0f
        private var longPressFired = false
        private val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop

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
