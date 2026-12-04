package io.github.lumiagg.gestureevo.quicknote

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import io.github.lumiagg.gestureevo.databinding.PinFloatingControlPanelBinding
import io.github.lumiagg.gestureevo.databinding.PinFloatingViewBinding
import io.github.lumiagg.gestureevo.floating.BaseFloatingWindow
import io.github.lumiagg.gestureevo.pin.PinDragSend
import io.github.lumiagg.gestureevo.utils.ClipboardUtils
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import io.github.lumiagg.gestureevo.utils.VibratorUtils
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs
import kotlin.math.roundToInt

/** Single quick-note overlay backed by an accessibility overlay window. */
class QuickNoteFloatingWindow(
    private val appContext: Context,
    scope: CoroutineScope,
    private val onStateChanged: (Int, Int, Boolean, Boolean, Float) -> Unit,
    private val onClosed: () -> Unit,
    private val onAlphaChanged: (Float) -> Unit = {},
) : BaseFloatingWindow(appContext, scope, TAG) {

    private var card: MaterialCardView? = null
    private var params: WindowManager.LayoutParams? = null
    private var content: TextView? = null
    private var fullText = ""
    private var docked = false
    private var dockedToStart = true
    private var deleteTarget: TextView? = null
    private var deleteTargetParams: WindowManager.LayoutParams? = null
    private var controlPanel: View? = null
    private var dockedYRatio = 0.5f
    private var noteAlpha = 1f
    private var textDragStarted = false
    private var downRawX = 0f
    private var downRawY = 0f
    private val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop
    private val longPressRunnable = Runnable {
        textDragStarted = true
        val started = startTextDrag()
        if (!started) {
            textDragStarted = false
            return@Runnable
        }
        VibratorUtils.vibrator(appContext, true)
    }
    private val screenWidth get() = appContext.resources.displayMetrics.widthPixels
    private val screenHeight get() = appContext.resources.displayMetrics.heightPixels
    private val cardSurfaceColor: Int
        get() {
            val surface = MaterialColors.getColor(
                DynamicColorUtils.dynamicThemedContext(appContext),
                com.google.android.material.R.attr.colorSurface,
                0,
            )
            return if (surface != 0) surface else DynamicColorUtils.surfaceContainerHighColor
        }

    fun show(note: QuickNoteStore.Note) {
        fullText = note.text
        val existing = card
        if (existing != null) {
            applyState(note, updateLayout = true)
            return
        }
        val view = buildCard(note)
        card = view
        val layoutParams = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                width = CARD_WIDTH_DP.dp(appContext),
                height = WindowManager.LayoutParams.WRAP_CONTENT,
                gravity = Gravity.TOP or Gravity.START,
                format = PixelFormat.TRANSLUCENT,
                x = note.x,
                y = note.y,
                title = "QuickNote",
            )
        }
        params = layoutParams
        applyState(note, updateLayout = false)
        // Add the delete target first so the note card stays above it while dragging.
        ensureDeleteTarget()
        addViewSafely(view, layoutParams)
        applyState(note, updateLayout = true)
    }

    private fun applyState(note: QuickNoteStore.Note, updateLayout: Boolean) {
        val p = params ?: return
        val view = card ?: return
        docked = note.docked
        dockedToStart = note.dockedToStart
        dockedYRatio = note.dockedYRatio
        noteAlpha = note.alpha.coerceIn(0.1f, 1f)
        if (docked) {
            p.width = DOCK_WIDTH_DP.dp(appContext)
            p.height = DOCK_HEIGHT_DP.dp(appContext)
            p.x = if (dockedToStart) -p.width / 2 else screenWidth - p.width / 2
            p.y = (dockedYRatio * screenHeight - p.height / 2).toInt()
                .coerceIn(0, (screenHeight - p.height).coerceAtLeast(0))
        } else {
            p.width = CARD_WIDTH_DP.dp(appContext)
            p.height = WindowManager.LayoutParams.WRAP_CONTENT
            p.x = note.x.coerceIn(0, (screenWidth - p.width).coerceAtLeast(0))
            p.y = note.y.coerceIn(0, (screenHeight - 120.dp(appContext)).coerceAtLeast(0))
        }
        applyAppearance()
        if (updateLayout) updateViewLayoutSafely(view, p)
    }

    private fun applyAppearance() {
        val view = card ?: return
        if (docked) {
            view.alpha = 1f
            view.radius = 20.dp(appContext).toFloat()
            view.setCardBackgroundColor(
                (DynamicColorUtils.primaryColor and 0x00FFFFFF) or 0xB4000000.toInt()
            )
            content?.apply {
                text = ""
                setPadding(0, 0, 0, 0)
            }
        } else {
            view.alpha = noteAlpha
            view.radius = 15.dp(appContext).toFloat()
            view.setCardBackgroundColor(cardSurfaceColor)
            content?.apply {
                text = fullText
                setTextColor(DynamicColorUtils.onSurfaceColor)
                textSize = 16f
                gravity = Gravity.TOP or Gravity.START
                setPadding(16.dp(appContext), 16.dp(appContext), 16.dp(appContext), 16.dp(appContext))
            }
        }
    }

    fun hide() {
        hideControlPanel()
        detachDeleteTarget()
        card?.let { detachViewSafely(it) }
        card = null
        params = null
        content = null
        docked = false
        noteAlpha = 1f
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
        val root = cardBinding.root
        root.setCardBackgroundColor(cardSurfaceColor)
        val dragHandler = DragHandler()
        root.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    textDragStarted = false
                    downRawX = event.rawX
                    downRawY = event.rawY
                    if (!docked) {
                        v.removeCallbacks(longPressRunnable)
                        v.postDelayed(
                            longPressRunnable,
                            ViewConfiguration.getLongPressTimeout().toLong(),
                        )
                    }
                    dragHandler.onTouch(v, event)
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!docked && !textDragStarted && dx * dx + dy * dy > touchSlop * touchSlop * 4f) {
                        v.removeCallbacks(longPressRunnable)
                    }
                    if (textDragStarted) true else dragHandler.onTouch(v, event)
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPressRunnable)
                    textDragStarted = false
                    dragHandler.onTouch(v, event)
                }

                else -> dragHandler.onTouch(v, event)
            }
        }
        return root
    }

    private fun toggleControlPanel() {
        if (controlPanel != null) {
            hideControlPanel()
            return
        }
        val currentCard = card ?: return
        val currentParams = params ?: return
        val binding = PinFloatingControlPanelBinding.inflate(LayoutInflater.from(appContext))
        binding.rotateButton.visibility = View.GONE
        binding.transparencySlider.value = currentCard.alpha.coerceIn(0.1f, 1f)
        binding.transparencySlider.addOnChangeListener { _, value, _ ->
            noteAlpha = value
            currentCard.alpha = value
        }
        binding.transparencySlider.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) = Unit
                override fun onStopTrackingTouch(slider: Slider) {
                    noteAlpha = slider.value
                    onAlphaChanged(noteAlpha)
                }
            }
        )
        binding.copyButton.setOnClickListener {
            ClipboardUtils.copyText(appContext, fullText)
            hideControlPanel()
        }
        binding.deleteButton.setOnClickListener {
            hideControlPanel()
            hide()
            onClosed()
        }
        val panel = binding.root
        val panelParams = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                width = WindowManager.LayoutParams.WRAP_CONTENT,
                height = WindowManager.LayoutParams.WRAP_CONTENT,
                gravity = Gravity.TOP or Gravity.START,
                format = PixelFormat.TRANSLUCENT,
                x = currentParams.x.coerceIn(0, (screenWidth - 280.dp(appContext)).coerceAtLeast(0)),
                y = (currentParams.y + currentCard.height + 4.dp(appContext))
                    .coerceAtMost((screenHeight - 120.dp(appContext)).coerceAtLeast(0)),
                title = "QuickNoteControls",
            )
        }
        controlPanel = panel
        addViewSafely(panel, panelParams)
    }

    private fun hideControlPanel() {
        controlPanel?.let { detachViewSafely(it) }
        controlPanel = null
    }

    private fun startTextDrag(): Boolean {
        val target = card ?: return false
        val text = fullText.trim()
        if (text.isEmpty() || !target.isAttachedToWindow) return false
        return PinDragSend.start(target, PinDragSend.clipForText(text))
    }

    private fun ensureDeleteTarget(): TextView? {
        val existing = deleteTarget
        if (existing != null) return existing
        val target = TextView(appContext).apply {
            text = appContext.getString(io.github.lumiagg.gestureevo.R.string.pin_pool_action_delete)
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 13f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadii = floatArrayOf(18.dp(appContext).toFloat(), 18.dp(appContext).toFloat(),
                    18.dp(appContext).toFloat(), 18.dp(appContext).toFloat(), 0f, 0f, 0f, 0f)
                setColor(0xFFE5484D.toInt())
                setStroke(2.dp(appContext), 0xFFFFDAD6.toInt())
            }
            alpha = 0f
            scaleX = 0.9f
            scaleY = 0.9f
        }
        val lp = WindowManager.LayoutParams().apply {
            configureAccessibilityOverlay(
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                width = DELETE_WIDTH_DP.dp(appContext),
                height = DELETE_HEIGHT_DP.dp(appContext),
                gravity = Gravity.TOP or Gravity.START,
                format = PixelFormat.TRANSLUCENT,
                x = (screenWidth - DELETE_WIDTH_DP.dp(appContext)) / 2,
                y = screenHeight - DELETE_HEIGHT_DP.dp(appContext) - 24.dp(appContext),
                title = "QuickNoteDelete",
            )
        }
        deleteTarget = target
        deleteTargetParams = lp
        addViewSafely(target, lp)
        return target
    }

    private fun showDeleteTarget() {
        val target = ensureDeleteTarget() ?: return
        target.animate().cancel()
        target.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140L).start()
    }

    private fun hideDeleteTarget() {
        val target = deleteTarget ?: return
        target.animate().cancel()
        target.animate().alpha(0f).setDuration(100L).start()
    }

    private fun detachDeleteTarget() {
        hideDeleteTarget()
        deleteTarget?.let { detachViewSafely(it) }
        deleteTarget = null
        deleteTargetParams = null
    }

    private fun setDeleteTargetActive(active: Boolean) {
        val target = deleteTarget ?: return
        target.animate().cancel()
        target.animate().scaleX(if (active) 1.06f else 1f)
            .scaleY(if (active) 1.06f else 1f)
            .alpha(1f)
            .setDuration(100L)
            .start()
    }

    private fun isOverDeleteTarget(rawX: Float, rawY: Float): Boolean {
        val top = (deleteTargetParams?.y ?: (screenHeight - DELETE_HEIGHT_DP.dp(appContext) - 24.dp(appContext))).toFloat()
        return rawY >= top - 24.dp(appContext) &&
            abs(rawX - screenWidth / 2f) <= (DELETE_WIDTH_DP.dp(appContext) / 2f + 24.dp(appContext))
    }

    private fun snapToEdge(toStart: Boolean) {
        val p = params ?: return
        val view = card ?: return
        docked = true
        dockedToStart = toStart
        val width = DOCK_WIDTH_DP.dp(appContext)
        val height = DOCK_HEIGHT_DP.dp(appContext)
        val centerY = p.y + view.height / 2
        dockedYRatio = (centerY.toFloat() / screenHeight.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
        p.width = width
        p.height = height
        p.x = if (toStart) -width / 2 else screenWidth - width / 2
        p.y = (dockedYRatio * screenHeight - height / 2).toInt()
            .coerceIn(0, (screenHeight - height).coerceAtLeast(0))
        hideControlPanel()
        applyAppearance()
        updateViewLayoutSafely(view, p)
        onStateChanged(if (toStart) 0 else screenWidth - width, p.y, true, toStart, dockedYRatio)
    }

    fun onOrientationChanged() {
        val p = params ?: return
        val view = card ?: return
        if (docked) {
            p.width = DOCK_WIDTH_DP.dp(appContext)
            p.height = DOCK_HEIGHT_DP.dp(appContext)
            p.x = if (dockedToStart) -p.width / 2 else screenWidth - p.width / 2
            p.y = (dockedYRatio * screenHeight - p.height / 2).toInt()
                .coerceIn(0, (screenHeight - p.height).coerceAtLeast(0))
        } else {
            p.x = p.x.coerceIn(0, (screenWidth - p.width).coerceAtLeast(0))
            p.y = p.y.coerceIn(0, (screenHeight - p.height).coerceAtLeast(0))
        }
        hideControlPanel()
        updateViewLayoutSafely(view, p)
    }

    private fun expandFromEdge() {
        val p = params ?: return
        val view = card ?: return
        val width = CARD_WIDTH_DP.dp(appContext)
        docked = false
        p.width = width
        p.height = WindowManager.LayoutParams.WRAP_CONTENT
        p.x = ((screenWidth - width) / 2).coerceAtLeast(0)
        p.y = ((screenHeight - 80.dp(appContext)) / 2).coerceAtLeast(0)
        applyAppearance()
        updateViewLayoutSafely(view, p)
        onStateChanged(p.x, p.y, false, dockedToStart, dockedYRatio)
    }

    private fun checkEdgeSnap() {
        val p = params ?: return
        val view = card ?: return
        val right = p.x + view.width
        when {
            p.x <= 24.dp(appContext) -> snapToEdge(true)
            right >= screenWidth - 24.dp(appContext) -> snapToEdge(false)
        }
    }

    private inner class DragHandler : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downRawX = 0f
        private var downRawY = 0f
        private var moved = false
        private val touchSlop = ViewConfiguration.get(appContext).scaledTouchSlop

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    moved = false
                    params?.let {
                        startX = it.x
                        startY = it.y
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!moved && dx * dx + dy * dy > touchSlop * touchSlop * 4f) {
                        moved = true
                        hideControlPanel()
                        if (!docked) showDeleteTarget()
                    }
                    if (!moved) return true
                    val p = params ?: return true
                    if (docked) {
                        when {
                            abs(dx) > 72.dp(appContext) -> expandFromEdge()
                            else -> {
                                p.y = (startY + dy).toInt()
                                dockedYRatio = ((p.y + p.height / 2f) / screenHeight.coerceAtLeast(1))
                                    .coerceIn(0.05f, 0.95f)
                            }
                        }
                    } else {
                        p.x = (startX + dx).toInt()
                        p.y = (startY + dy).toInt()
                    }
                    updateViewLayoutSafely(v, p)
                    if (!docked) setDeleteTargetActive(isOverDeleteTarget(event.rawX, event.rawY))
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val isUp = event.actionMasked == MotionEvent.ACTION_UP
                    if (isUp && !docked && isOverDeleteTarget(event.rawX, event.rawY)) {
                        hide()
                        onClosed()
                        return true
                    }
                    hideDeleteTarget()
                    if (!moved && isUp) {
                        if (docked) {
                            expandFromEdge()
                        } else {
                            toggleControlPanel()
                        }
                        return true
                    }
                    if (moved) {
                        if (docked) {
                            val p = params ?: return true
                            val centerX = p.x + p.width / 2f
                            if (centerX > 72.dp(appContext) && centerX < screenWidth - 72.dp(appContext)) {
                                expandFromEdge()
                            } else {
                                snapToEdge(centerX < screenWidth / 2f)
                            }
                        } else {
                            checkEdgeSnap()
                            if (!docked) {
                                params?.let { onStateChanged(it.x, it.y, false, dockedToStart, dockedYRatio) }
                            }
                        }
                    }
                    return true
                }
            }
            return false
        }
    }

    companion object {
        private const val TAG = "QuickNote"
        private const val CARD_WIDTH_DP = 280
        private const val DOCK_WIDTH_DP = 40
        private const val DOCK_HEIGHT_DP = 76
        private const val DELETE_WIDTH_DP = 180
        private const val DELETE_HEIGHT_DP = 72
    }
}

private fun Int.dp(context: Context): Int =
    (this * context.resources.displayMetrics.density + 0.5f).roundToInt()
