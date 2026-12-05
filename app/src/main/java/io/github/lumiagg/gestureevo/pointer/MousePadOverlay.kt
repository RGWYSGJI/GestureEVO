package io.github.lumiagg.gestureevo.pointer

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.lumiagg.gestureevo.utils.dp2px

/**
 * Action overlay shown only while the pointer is in mouse mode.
 *
 * The touch pad is a rectangle: the four direction buttons stay on its inner long edge (the
 * "x" edge, left or right), a scroll wheel and the long-press button share the top short
 * edge, and the quick-bottom and close buttons sit on the bottom short edge.
 */
class MousePadOverlay(
    context: Context,
    private val onDirectionPress: (Direction) -> Unit,
    private val onDirectionRelease: () -> Unit,
    private val onWheelScroll: (Float) -> Unit,
    private val onWheelRelease: (Float) -> Unit,
    private val onLongPress: () -> Unit,
    private val onQuickScroll: (Boolean) -> Unit,
    private val onClose: () -> Unit,
) : FrameLayout(context) {

    enum class Direction { UP, DOWN, LEFT, RIGHT }

    private val topBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val bottomBar = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val directionStrip = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val buttons = linkedMapOf<Direction, TextView>()
    private val actionButtons = mutableListOf<TextView>()
    private var buttonBackgroundAlpha = DEFAULT_BUTTON_BACKGROUND_ALPHA
    private var buttonTextAlpha = DEFAULT_BUTTON_TEXT_ALPHA
    private lateinit var wheelView: MouseScrollWheelView
    private lateinit var quickTopButton: TextView
    private lateinit var quickBottomButton: TextView
    private lateinit var closeButton: TextView
    private lateinit var longPressButton: TextView
    private var activeDirection: Direction? = null
    private val glyphPaint = Paint()
    private var closeArmed = false
    private var lastCloseTapAt = 0L
    private val closeReset = Runnable {
        closeArmed = false
        lastCloseTapAt = 0L
    }

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

        val topBarHeight = TOP_BAR_HEIGHT_DP.dp2px.toInt()
        val bottomBarHeight = BOTTOM_BAR_HEIGHT_DP.dp2px.toInt()
        addView(
            topBar,
            LayoutParams(LayoutParams.MATCH_PARENT, topBarHeight, Gravity.TOP),
        )
        addView(
            bottomBar,
            LayoutParams(LayoutParams.MATCH_PARENT, bottomBarHeight, Gravity.BOTTOM),
        )
        addView(
            directionStrip,
            LayoutParams(STRIP_WIDTH_DP.dp2px.toInt(), LayoutParams.MATCH_PARENT, Gravity.END).apply {
                topMargin = topBarHeight
                // The bottom row no longer has a spacer; the inner column is empty there.
                // Let the direction strip continue down through that column.
                bottomMargin = 0
            },
        )

        // Top short edge: canonical order is wheel, quick-top, long-press.
        // setTouchPadSide() mirrors this order when the pad is on the left.
        wheelView = MouseScrollWheelView(context, onWheelScroll, onWheelRelease)
        topBar.addView(
            wheelView,
            LinearLayout.LayoutParams(
                WHEEL_WIDTH_DP.dp2px.toInt(),
                WHEEL_HEIGHT_DP.dp2px.toInt(),
            ),
        )
        quickTopButton = addActionButton(
            topBar,
            edgeArrowLabel(up = true),
            vertical = false,
            pressedColor = BUTTON_ON_COLOR,
        ) {
            onQuickScroll(true)
        }
        longPressButton = addActionButton(topBar, "长按", vertical = false) {
            onLongPress()
        }
        // Only the wheel grows downward into the 98dp top bar; keep the two
        // adjacent actions at 44dp height so they do not become oversized touch targets.
        listOf(quickTopButton, longPressButton).forEach { button ->
            button.layoutParams = (button.layoutParams as LinearLayout.LayoutParams).apply {
                height = 44f.dp2px.toInt()
                gravity = Gravity.TOP
            }
        }

        // Inner long edge: the existing four directions, unchanged in order.
        addDirectionButton(Direction.UP, "↑")
        addDirectionButton(Direction.DOWN, "↓")
        addDirectionButton(Direction.LEFT, "←")
        addDirectionButton(Direction.RIGHT, "→")

        // Bottom short edge: quick-bottom and close sit under the top action columns.
        // U+21D1/U+21D3 live in the ordinary Arrows block, which is much more widely
        // covered than Supplemental Arrows-B; keep a plain-arrow fallback for ROMs
        // that still lack them.
        quickBottomButton = addActionButton(
            bottomBar,
            edgeArrowLabel(up = false),
            vertical = false,
            pressedColor = BUTTON_ON_COLOR,
        ) {
            onQuickScroll(false)
        }
        closeButton = addActionButton(
            bottomBar,
            "关闭",
            vertical = false,
            pressedColor = BUTTON_ARMED_COLOR,
        ) {
            handleCloseTap()
        }
        listOf(quickBottomButton, closeButton).forEach { button ->
            button.layoutParams = (button.layoutParams as LinearLayout.LayoutParams).apply {
                height = 44f.dp2px.toInt()
                gravity = Gravity.BOTTOM
            }
        }

        visibility = View.GONE
        applySideLayout(touchPadOnLeft = false)
    }

    private fun addDirectionButton(direction: Direction, label: String) {
        val button = addActionButton(directionStrip, label, vertical = true) {}
        button.setOnClickListener(null)
        button.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (activeDirection == null) {
                        activeDirection = direction
                        view.isPressed = true
                        setButtonColor(view as TextView, BUTTON_ON_COLOR)
                        onDirectionPress(direction)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (activeDirection == direction) {
                        activeDirection = null
                        view.isPressed = false
                        setButtonColor(view as TextView, BUTTON_OFF_COLOR)
                        onDirectionRelease()
                    }
                    true
                }
                else -> true
            }
        }
        buttons[direction] = button
    }

    /**
     * True when the point starts on an actual control or in the small gap between
     * adjacent controls. Empty space inside the top/bottom bars is not a control:
     * the quick-top and long-press buttons only occupy 44dp of the 98dp top bar,
     * so their lower empty area must stay draggable.
     */
    fun isPointOnControls(x: Float, y: Float): Boolean {
        val slop = CONTROL_GAP_DP.dp2px
        val rect = Rect()
        fun contains(view: View): Boolean {
            offsetDescendantRectToMyCoords(view, rect)
            return x >= rect.left - slop && x <= rect.right + slop &&
                y >= rect.top - slop && y <= rect.bottom + slop
        }
        return contains(wheelView) || contains(quickTopButton) || contains(longPressButton) ||
            buttons.values.any(::contains) ||
            contains(quickBottomButton) || contains(closeButton)
    }

    /** Stops a direction hold if the pad is hidden while the finger is still down. */
    fun cancelDirectionHold() {
        val direction = activeDirection ?: return
        activeDirection = null
        buttons[direction]?.let {
            it.isPressed = false
            setButtonColor(it, BUTTON_OFF_COLOR)
        }
        onDirectionRelease()
    }

    private fun edgeArrowLabel(up: Boolean): String {
        val symbol = if (up) "\u21D1" else "\u21D3"
        return if (glyphPaint.hasGlyph(symbol)) symbol else if (up) "↑" else "↓"
    }

    private fun addActionButton(
        parent: LinearLayout,
        label: String,
        vertical: Boolean,
        pressedColor: Int? = null,
        action: () -> Unit,
    ): TextView {
        val button = TextView(context).apply {
            text = label
            textSize = if (label.length > 1) 14f else 18f
            gravity = Gravity.CENTER
            setTextColor(buttonTextColor())
            isClickable = true
            isFocusable = false
            background = buttonBackground(BUTTON_OFF_COLOR)
            setOnClickListener { action() }
            if (pressedColor != null) {
                setOnTouchListener { view, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN ->
                            setButtonColor(view as TextView, pressedColor)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                            setButtonColor(view as TextView, BUTTON_OFF_COLOR)
                    }
                    false
                }
            }
        }
        actionButtons += button
        val params = if (vertical) {
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        } else {
            LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                1f,
            )
        }
        params.apply {
            val margin = 2f.dp2px.toInt()
            setMargins(margin, margin, margin, margin)
        }
        parent.addView(button, params)
        return button
    }

    private fun handleCloseTap() {
        val now = SystemClock.uptimeMillis()
        if (closeArmed && now - lastCloseTapAt in 1L..CLOSE_DOUBLE_TAP_MS) {
            closeArmed = false
            lastCloseTapAt = 0L
            removeCallbacks(closeReset)
            onClose()
            return
        }
        closeArmed = true
        lastCloseTapAt = now
        removeCallbacks(closeReset)
        postDelayed(closeReset, CLOSE_DOUBLE_TAP_MS)
    }

    fun setLongPressActive(active: Boolean) {
        longPressButton.text = if (active) "结束" else "长按"
        setButtonColor(longPressButton, if (active) BUTTON_ON_COLOR else BUTTON_OFF_COLOR)
    }

    /** Applies 0-100 opacity to the resting button background and label text. */
    fun setButtonAlphas(backgroundPercent: Int, textPercent: Int) {
        buttonBackgroundAlpha = backgroundPercent.coerceIn(0, 100)
        buttonTextAlpha = textPercent.coerceIn(0, 100)
        actionButtons.forEach { button ->
            button.setTextColor(buttonTextColor())
            button.background = buttonBackground(BUTTON_OFF_COLOR)
        }
    }

    /** [touchPadOnLeft] is true when the pad itself occupies the left side of the screen. */
    fun setTouchPadSide(touchPadOnLeft: Boolean) {
        val params = directionStrip.layoutParams as LayoutParams
        params.gravity = if (touchPadOnLeft) Gravity.END else Gravity.START
        directionStrip.layoutParams = params
        applySideLayout(touchPadOnLeft)
    }

    /**
     * The right-side pad is the canonical layout. The left-side pad is its horizontal mirror:
     * the wheel joins the direction strip on the right/inner edge, and the bottom actions swap.
     */
    private fun applySideLayout(touchPadOnLeft: Boolean) {
        if (!::wheelView.isInitialized) return
        val margin = 2f.dp2px.toInt()
        // Keep the outer edges flush and the inter-button gaps at 2dp + 2dp.
        // The bottom row has no spacer child; its empty wheel column is horizontal padding.
        val bottomInset = (WHEEL_WIDTH_DP + 2f).dp2px.toInt()
        if (touchPadOnLeft) {
            setBarMargins(longPressButton, 0, 0, margin, 0)
            setBarMargins(quickTopButton, margin, 0, margin, 0)
            setBarMargins(wheelView, margin, 0, 0, 0)
            setBarMargins(closeButton, 0, 0, margin, 0)
            setBarMargins(quickBottomButton, margin, 0, margin, 0)
            bottomBar.setPadding(0, 0, bottomInset, 0)
            arrangeBar(topBar, longPressButton, quickTopButton, wheelView)
            arrangeBar(bottomBar, closeButton, quickBottomButton)
        } else {
            setBarMargins(wheelView, 0, 0, margin, 0)
            setBarMargins(quickTopButton, margin, 0, margin, 0)
            setBarMargins(longPressButton, margin, 0, 0, 0)
            setBarMargins(quickBottomButton, margin, 0, margin, 0)
            setBarMargins(closeButton, margin, 0, 0, 0)
            bottomBar.setPadding(bottomInset, 0, 0, 0)
            arrangeBar(topBar, wheelView, quickTopButton, longPressButton)
            arrangeBar(bottomBar, quickBottomButton, closeButton)
        }
    }

    private fun setBarMargins(view: View, left: Int, top: Int, right: Int, bottom: Int) {
        val params = view.layoutParams as? LinearLayout.LayoutParams ?: return
        params.setMargins(left, top, right, bottom)
        view.layoutParams = params
    }

    private fun arrangeBar(bar: LinearLayout, vararg children: View) {
        val params = children.map { it.layoutParams as? LinearLayout.LayoutParams }
        bar.removeAllViews()
        children.forEachIndexed { index, child ->
            (child.parent as? ViewGroup)?.removeView(child)
            val childParams = params[index]
            if (childParams != null) {
                bar.addView(child, childParams)
            } else {
                bar.addView(child)
            }
        }
    }

    override fun onDetachedFromWindow() {
        cancelDirectionHold()
        removeCallbacks(closeReset)
        super.onDetachedFromWindow()
    }

    private fun setButtonColor(button: TextView, color: Int) {
        button.background = buttonBackground(color)
    }

    private fun buttonTextColor(): Int = ColorUtils.setAlphaComponent(
        Color.WHITE,
        buttonTextAlpha * 255 / 100,
    )

    private fun buttonBackground(color: Int): GradientDrawable = GradientDrawable().apply {
        cornerRadius = 10f.dp2px
        if (color == BUTTON_OFF_COLOR) {
            setColor(
                ColorUtils.setAlphaComponent(
                    BUTTON_OFF_BASE_COLOR,
                    buttonBackgroundAlpha * 255 / 100,
                )
            )
            setStroke(
                1f.dp2px.toInt(),
                ColorUtils.setAlphaComponent(
                    BUTTON_BORDER_BASE_COLOR,
                    buttonBackgroundAlpha * 255 / 100,
                ),
            )
        } else {
            setColor(color)
        }
    }

    private companion object {
        const val STRIP_WIDTH_DP = 44f
        const val WHEEL_WIDTH_DP = 44f
        const val WHEEL_HEIGHT_DP = 94f
        const val TOP_BAR_HEIGHT_DP = 98f
        const val CONTROL_GAP_DP = 2f
        // The bottom buttons carry 2dp top/bottom margins. A 48dp bar gives them
        // the same 44dp content height as the top quick-top and long-press buttons.
        const val BOTTOM_BAR_HEIGHT_DP = 48f
        const val BUTTON_OFF_COLOR = 0x26000000
        const val BUTTON_OFF_BASE_COLOR = 0xFF000000.toInt()
        const val BUTTON_BORDER_BASE_COLOR = 0xFFFFFFFF.toInt()
        const val DEFAULT_BUTTON_BACKGROUND_ALPHA = 15
        const val DEFAULT_BUTTON_TEXT_ALPHA = 95
        val BUTTON_ON_COLOR = 0xB34CAF50.toInt()
        val BUTTON_ARMED_COLOR = 0xB3D32F2F.toInt()
        const val CLOSE_DOUBLE_TAP_MS = 300L
    }
}
