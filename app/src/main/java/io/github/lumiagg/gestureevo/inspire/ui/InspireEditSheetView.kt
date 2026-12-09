package io.github.lumiagg.gestureevo.inspire.ui

import android.animation.ValueAnimator
import android.content.Context
import android.text.InputType
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.InspireEditSheetViewBinding
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import io.github.lumiagg.gestureevo.utils.ime.ImeInsetFollower

class InspireEditSheetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private val binding =
        InspireEditSheetViewBinding.inflate(LayoutInflater.from(context), this, true)

    private var imeFollower: ImeInsetFollower? = null

    private var imeRetryPosted = false

    init {
        orientation = VERTICAL
        binding.root.layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
    }

    fun bind(
        title: String,
        hint: String,
        scopeText: String?,
        defaultText: String,
        showCancelButton: Boolean = true,
        confirmValidator: ((String) -> Boolean)? = null,
        onCancel: () -> Unit,
        onConfirm: (String) -> Unit,
    ) = with(binding) {
        this.title.text = title
        textInputLayout.hint = hint
        scopeCard.visibility = if (scopeText == null) View.GONE else View.VISIBLE
        scopeLabel.visibility = if (scopeText == null) View.GONE else View.VISIBLE
        scopeValue.visibility = if (scopeText == null) View.GONE else View.VISIBLE
        scopeValue.text = scopeText.orEmpty()
        inputField.apply {
            inputType =
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            setText(defaultText)
            setSelection(text?.length ?: 0)
        }
        btnCancel.visibility = if (showCancelButton) View.VISIBLE else View.GONE
        btnCancel.setOnClickListener { onCancel() }
        btnConfirm.setOnClickListener {
            val value = inputField.text?.toString().orEmpty()
            if (confirmValidator?.invoke(value) == false) return@setOnClickListener
            onConfirm(value)
        }
    }

    /**
     * Requests the IME for the editor. The first call often lands before the dialog window has
     * focus (quick note opens the sheet from onCreate), where showSoftInput is silently ignored,
     * so the caller re-invokes this once the window gains focus and one short retry is queued.
     */
    fun focusEditorAndShowKeyboard() {
        binding.inputField.post {
            val field = binding.inputField
            if (!field.isAttachedToWindow) return@post
            field.requestFocus()
            field.setSelection(field.text?.length ?: 0)
            requestIme(field)
            if (!imeRetryPosted) {
                imeRetryPosted = true
                field.postDelayed({ if (field.isFocused) requestIme(field) }, IME_RETRY_DELAY_MILLIS)
            }
        }
    }

    private fun requestIme(field: View) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
    }

    /**
     * The sheet keeps a fixed height, so the keyboard has to be compensated on the content
     * itself. The follower owns the whole IME sequence (baseline + per-frame values), which
     * keeps a docked keyboard from moving the content once with the end state and once again
     * with the animation.
     */
    fun followImeInsets() {
        if (imeFollower != null) return
        imeFollower = ImeInsetFollower(
            root = binding.root,
            mode = ImeInsetFollower.Mode.PADDING,
        ).also { it.attach() }
    }
}

fun showInspireEditBottomSheet(
    context: Context,
    title: String,
    hint: String,
    scopeText: String?,
    defaultText: String,
    disableDragToDismiss: Boolean = true,
    showCancelButton: Boolean = true,
    confirmValidator: ((String) -> Boolean)? = null,
    heightFraction: Float = 0.9f,
    fixedHeightDp: Int? = null,
    onCancel: (() -> Unit)? = null,
    onConfirm: (String) -> Unit,
    animateEntrance: Boolean = false,
): BottomSheetDialog {
    val dialog =
        BottomSheetDialog(context, R.style.ThemeOverlay_BottomSheetDialog_Scrollable)
    dialog.window?.let { window ->
        // The window must stay full height so the keyboard is compensated by the content
        // instead of resizing the window behind its back.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
    }
    dialog.setCanceledOnTouchOutside(!disableDragToDismiss)

    val contentView = InspireEditSheetView(context)
    contentView.bind(
        title = title,
        hint = hint,
        scopeText = scopeText,
        defaultText = defaultText,
        showCancelButton = showCancelButton,
        confirmValidator = confirmValidator,
        onCancel = {
            dialog.dismiss()
            onCancel?.invoke()
        },
        onConfirm = {
            onConfirm(it)
            dialog.dismiss()
        }
    )
    dialog.setContentView(contentView)
    dialog.setOnCancelListener { onCancel?.invoke() }
    if (fixedHeightDp == null) {
        contentView.followImeInsets()
    }
    // Quick note opens this sheet before its host window has focus, where the IME request is
    // dropped. The entrance animation has to finish first, otherwise the slide and the keyboard
    // fight over the same frames.
    var entranceFinished = !animateEntrance
    var pendingImeOffset = 0
    var sheetImeFollower: ImeInsetFollower? = null

    dialog.setOnShowListener { shownDialog ->
        val bottomSheet = (shownDialog as BottomSheetDialog)
            .findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)

        bottomSheet?.let { sheet ->
            DynamicColorUtils.applyBottomSheetSurface(shownDialog)
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                isDraggable = !disableDragToDismiss
                skipCollapsed = true
                isFitToContents = true
                isHideable = !disableDragToDismiss
            }
            val windowHeight = sheet.context.resources.displayMetrics.heightPixels
            val sheetHeight = if (fixedHeightDp != null) {
                (fixedHeightDp * sheet.resources.displayMetrics.density).toInt()
            } else {
                (windowHeight * heightFraction.coerceIn(0.3f, 1f)).toInt()
            }
            sheet.layoutParams.height = sheetHeight
            sheet.requestLayout()
            if (fixedHeightDp != null) {
                val maxLift = (windowHeight - sheetHeight).coerceAtLeast(0)
                sheetImeFollower = ImeInsetFollower(
                    root = contentView,
                    mode = ImeInsetFollower.Mode.TRANSLATE,
                ) { offset ->
                    pendingImeOffset = offset
                    if (entranceFinished) {
                        sheet.translationY = -offset.coerceIn(0, maxLift).toFloat()
                    }
                }.also { it.attach() }
            }
            if (animateEntrance) {
                animateSheetEntrance(shownDialog as BottomSheetDialog, sheet)
            }
        }

        if (animateEntrance) {
            // Give the slide the stage first so the keyboard cannot fight it for the same frames.
            contentView.postDelayed({
                entranceFinished = true
                if (fixedHeightDp != null) {
                    bottomSheet?.let { sheet ->
                        val windowHeight = sheet.context.resources.displayMetrics.heightPixels
                        val maxLift = (windowHeight - sheet.height).coerceAtLeast(0)
                        sheet.translationY = -pendingImeOffset.coerceIn(0, maxLift).toFloat()
                    }
                }
                contentView.focusEditorAndShowKeyboard()
            }, ENTRANCE_DURATION_MILLIS)
        } else {
            contentView.focusEditorAndShowKeyboard()
        }
        ViewCompat.requestApplyInsets(contentView)
    }

    dialog.show()
    dialog.setOnDismissListener { sheetImeFollower?.detach() }
    // Quick note opens this sheet before its host window has focus, where the IME request is
    // dropped. Retry once the dialog window actually gains focus.
    dialog.window?.decorView?.viewTreeObserver?.addOnWindowFocusChangeListener { hasFocus ->
        if (hasFocus && entranceFinished) contentView.focusEditorAndShowKeyboard()
    }
    return dialog
}

/**
 * Slides the sheet up and fades it in with the same easing and duration as the
 * quick search panel. The transparent activity host disables window animations,
 * so the motion has to be driven by hand.
 */
private fun animateSheetEntrance(dialog: BottomSheetDialog, sheet: FrameLayout) {
    val offset = sheet.resources.getDimension(R.dimen.quick_search_motion_offset_large)
    val window = dialog.window
    val targetDim = window?.attributes?.dimAmount ?: 0f
    window?.let {
        val params = it.attributes
        params.dimAmount = 0f
        it.attributes = params
    }
    sheet.translationY = offset
    sheet.alpha = 0f
    ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ENTRANCE_DURATION_MILLIS
        interpolator = FastOutSlowInInterpolator()
        addUpdateListener { animator ->
            val progress = animator.animatedValue as Float
            val move = ((progress - 0.12f) / 0.88f).coerceIn(0f, 1f)
            sheet.translationY = offset * (1f - move)
            sheet.alpha = (progress / 0.98f).coerceIn(0f, 1f)
            window?.let {
                val params = it.attributes
                params.dimAmount = targetDim * (progress / 0.96f).coerceIn(0f, 1f)
                it.attributes = params
            }
        }
        start()
    }
}

private const val ENTRANCE_DURATION_MILLIS = 420L
private const val IME_RETRY_DELAY_MILLIS = 250L
