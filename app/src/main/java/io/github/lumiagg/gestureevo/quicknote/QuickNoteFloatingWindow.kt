package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import io.github.lumiagg.gestureevo.floating.BaseFloatingWindow
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import kotlinx.coroutines.CoroutineScope

/** Single quick-note overlay backed by an accessibility overlay window. */
class QuickNoteFloatingWindow(
    context: Context,
    scope: CoroutineScope,
    private val onMoved: (Int, Int) -> Unit,
    private val onClosed: () -> Unit,
) : BaseFloatingWindow(context, scope, TAG) {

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
        val initialX = if (hasPosition) note.x else 24.dp(context)
        val initialY = if (hasPosition) note.y else 160.dp(context)
        val layoutParams = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                width = (280f.dp(context)).toInt(),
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
        val card = MaterialCardView(context).apply {
            radius = 16f.dp(context)
            cardElevation = 6f.dp(context)
            setCardBackgroundColor(DynamicColorUtils.surfaceContainerHighColor)
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12.dp(context), 8.dp(context), 12.dp(context), 12.dp(context))
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = context.getString(io.github.lumiagg.gestureevo.R.string.quick_note_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(DynamicColorUtils.onSurfaceVariantColor)
        }
        val close = ImageButton(context).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            background = null
            contentDescription = context.getString(io.github.lumiagg.gestureevo.R.string.quick_note_close)
            setOnClickListener {
                hide()
                onClosed()
            }
        }
        header.addView(title, LinearLayout.LayoutParams(0, 48.dp(context), 1f))
        header.addView(close, LinearLayout.LayoutParams(48.dp(context), 48.dp(context)))
        content = TextView(context).apply {
            text = note.text
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(DynamicColorUtils.onSurfaceColor)
            setPadding(0, 4.dp(context), 0, 4.dp(context))
        }
        root.addView(header)
        root.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ))
        card.addView(root)
        card.setOnTouchListener(DragHandler(note.x, note.y))
        return card
    }

    private inner class DragHandler(
        private var startX: Int,
        private var startY: Int,
    ) : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val p = params ?: return true
                    p.x = (startX + event.rawX - downRawX).toInt()
                    p.y = (startY + event.rawY - downRawY).toInt()
                    updateViewLayoutSafely(v, p)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val p = params ?: return true
                    startX = p.x
                    startY = p.y
                    onMoved(p.x, p.y)
                    return true
                }
            }
            return false
        }
    }

    companion object {
        private const val TAG = "QuickNote"
    }
}

private fun Float.dp(context: Context): Int =
    (this * context.resources.displayMetrics.density + 0.5f).toInt()

private fun Int.dp(context: Context): Int = toFloat().dp(context)
