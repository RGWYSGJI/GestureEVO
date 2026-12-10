package io.github.lumiagg.gestureevo.inspire.ui

import android.content.Context
import android.text.InputType
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.InspireEditSheetViewBinding
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils

class InspireEditSheetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private val binding =
        InspireEditSheetViewBinding.inflate(LayoutInflater.from(context), this, true)

    init {
        orientation = VERTICAL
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
            minLines = 3
            maxLines = 6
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

    fun focusEditorAndShowKeyboard() {
        binding.inputField.post {
            binding.inputField.requestFocus()
            binding.inputField.setSelection(binding.inputField.text?.length ?: 0)
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(binding.inputField, InputMethodManager.SHOW_IMPLICIT)
        }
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
    onCancel: (() -> Unit)? = null,
    onConfirm: (String) -> Unit,
): BottomSheetDialog {
    val dialog =
        BottomSheetDialog(context, R.style.ThemeOverlay_BottomSheetDialog_Scrollable)
    dialog.window?.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
    )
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
    // Route the system back gesture (including predictive back) through cancel() so the
    // sheet leaves with the same window animation as the cancel button.
    dialog.onBackPressedDispatcher.addCallback(
        object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (dialog.isShowing) dialog.cancel()
            }
        }
    )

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
            val fraction = heightFraction.coerceIn(0.3f, 1f)
            sheet.layoutParams.height = (windowHeight * fraction).toInt()
            sheet.requestLayout()
        }

        contentView.focusEditorAndShowKeyboard()
    }

    dialog.show()
    return dialog
}
