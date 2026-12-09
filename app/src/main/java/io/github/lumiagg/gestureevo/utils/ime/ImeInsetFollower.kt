package io.github.lumiagg.gestureevo.utils.ime

import android.os.Build
import android.view.View
import androidx.core.view.OnApplyWindowInsetsListener
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * Single source of truth for the bottom IME inset.
 *
 * The platform dispatches the end-state insets before and during the keyboard animation.
 * Applying those values straight to the layout moves the content once with the final value
 * and then again with the animation, which is what makes a docked keyboard look like a jump.
 * This follower captures the real value when the animation starts and reports frame values
 * instead, so consumers only ever see a continuous sequence.
 *
 * [Mode.PADDING] keeps the bottom padding in sync with the keyboard (the content scrolls inside
 * its container). [Mode.OFFSET] leaves the layout untouched and reports how far the content has
 * to be translated; use it when re-measuring mid-animation would reorder a list.
 * [Mode.TRANSLATE] pads the navigation bar only and reports the keyboard delta, so a container
 * can be lifted above the keyboard without changing its measured height.
 */
class ImeInsetFollower(
    private val root: View,
    private val mode: Mode,
    private val onInsets: (WindowInsetsCompat) -> Unit = {},
    private val onOffset: (offsetPx: Int) -> Unit = {},
) : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE),
    OnApplyWindowInsetsListener {

    enum class Mode { PADDING, OFFSET, TRANSLATE }

    private val imeType = WindowInsetsCompat.Type.ime()
    private val barsType = WindowInsetsCompat.Type.systemBars()
    private val bottomTypes = imeType or barsType

    private var basePaddingBottom = 0
    private var settledBottom = 0
    private var startBottom = 0
    private var animating = false
    private var attached = false
    private val settleRunnable = Runnable { settle() }

    fun attach(followAnimation: Boolean = true) {
        if (!attached) {
            basePaddingBottom = root.paddingBottom
            attached = true
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, this)
        if (followAnimation && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ViewCompat.setWindowInsetsAnimationCallback(root, this)
        }
    }

    fun detach() {
        root.removeCallbacks(settleRunnable)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ViewCompat.setWindowInsetsAnimationCallback(root, null)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, null)
        animating = false
        attached = false
    }

    fun refresh() {
        if (root.isAttachedToWindow) ViewCompat.requestApplyInsets(root)
    }

    /**
     * Commits the current insets and drops any in-flight offset. Call it when the window loses
     * focus, or when an animation is known to be stuck and its end callback will never arrive.
     */
    fun settle() {
        val insets = ViewCompat.getRootWindowInsets(root) ?: return
        animating = false
        settledBottom = bottomInset(insets)
        applyPadding(insets)
        emitOffset(insets, settled = true)
        onInsets(insets)
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        if (!animating) {
            settledBottom = bottomInset(insets)
            applyPadding(insets)
            emitOffset(insets, settled = true)
            onInsets(insets)
        }
        return insets
    }

    override fun onPrepare(animation: WindowInsetsAnimationCompat) {
        if (animation.typeMask and imeType == 0) return
        root.removeCallbacks(settleRunnable)
        animating = true
        startBottom = settledBottom
        // TRANSLATE keeps reporting the live delta; resetting it here would drop the container
        // for one frame when the keyboard starts to hide.
        if (mode != Mode.TRANSLATE) onOffset(0)
    }

    override fun onStart(
        animation: WindowInsetsAnimationCompat,
        bounds: WindowInsetsAnimationCompat.BoundsCompat,
    ): WindowInsetsAnimationCompat.BoundsCompat {
        // Some IMEs stop sending frames without delivering an end callback; commit what the
        // window already has instead of leaving the layout frozen mid-animation.
        if (animation.typeMask and imeType != 0 && animation.durationMillis >= 0) {
            root.postDelayed(settleRunnable, animation.durationMillis + 64L)
        }
        return bounds
    }

    override fun onProgress(
        insets: WindowInsetsCompat,
        runningAnimations: MutableList<WindowInsetsAnimationCompat>,
    ): WindowInsetsCompat {
        if (!animating) return insets
        applyPadding(insets)
        emitOffset(insets, settled = false)
        return insets
    }

    override fun onEnd(animation: WindowInsetsAnimationCompat) {
        if (animation.typeMask and imeType == 0) return
        root.removeCallbacks(settleRunnable)
        animating = false
        val insets = ViewCompat.getRootWindowInsets(root)
        if (insets == null) {
            onOffset(0)
            return
        }
        settledBottom = bottomInset(insets)
        applyPadding(insets)
        emitOffset(insets, settled = true)
        onInsets(insets)
    }

    private fun applyPadding(insets: WindowInsetsCompat) {
        val bottom = when (mode) {
            Mode.PADDING -> maxOf(barsInset(insets), imeInset(insets))
            Mode.TRANSLATE -> barsInset(insets)
            Mode.OFFSET -> return
        }
        root.updatePadding(bottom = basePaddingBottom + bottom)
    }

    private fun emitOffset(insets: WindowInsetsCompat, settled: Boolean) {
        when (mode) {
            Mode.PADDING -> if (settled) onOffset(0)
            Mode.OFFSET -> onOffset(if (settled) 0 else bottomInset(insets) - startBottom)
            Mode.TRANSLATE -> onOffset(keyboardDelta(insets))
        }
    }

    private fun bottomInset(insets: WindowInsetsCompat): Int =
        insets.getInsets(bottomTypes).bottom

    private fun barsInset(insets: WindowInsetsCompat): Int =
        insets.getInsets(barsType).bottom

    private fun imeInset(insets: WindowInsetsCompat): Int =
        insets.getInsets(imeType).bottom

    private fun keyboardDelta(insets: WindowInsetsCompat): Int =
        (bottomInset(insets) - barsInset(insets)).coerceAtLeast(0)
}
