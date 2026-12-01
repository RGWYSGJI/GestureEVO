package io.github.lumiagg.gestureevo.settings.ui

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.StringRes
import com.google.android.material.R as MaterialR
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.slider.LabelFormatter
import com.google.android.material.slider.Slider
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.BottomSheetPointerTouchAreaOffsetBinding
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import kotlin.math.roundToInt

/**
 * Shared single-value slider sheet used by pointer size, touch pad speed and
 * touch-area offset settings.
 */
class SettingsSliderBottomSheet(
    private val activity: Activity,
    @StringRes private val titleRes: Int,
    initialValue: Float,
    private val valueFrom: Float,
    private val valueTo: Float,
    private val stepSize: Float,
    private val formatValue: (Float) -> String,
    private val onValueChanged: (Float) -> Unit,
) {
    private lateinit var bottomSheetDialog: BottomSheetDialog
    private lateinit var binding: BottomSheetPointerTouchAreaOffsetBinding
    private val normalizedInitialValue = normalize(initialValue)

    fun show() {
        initBottomSheet()
        setupBottomSheetBehavior()
        bindCurrentValue()
        bottomSheetDialog.show()
    }

    private fun initBottomSheet() {
        binding =
            BottomSheetPointerTouchAreaOffsetBinding.inflate(LayoutInflater.from(activity))
        bottomSheetDialog =
            BottomSheetDialog(activity, R.style.ThemeOverlay_BottomSheetDialog_Scrollable)
        bottomSheetDialog.setContentView(binding.root)
        binding.titleText.setText(titleRes)

        binding.touchAreaOffsetSlider.apply {
            valueFrom = this@SettingsSliderBottomSheet.valueFrom
            valueTo = this@SettingsSliderBottomSheet.valueTo
            stepSize = this@SettingsSliderBottomSheet.stepSize
            setLabelFormatter(LabelFormatter { value -> formatValue(value) })
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) = Unit

                override fun onStopTrackingTouch(slider: Slider) {
                    onValueChanged(slider.value)
                }
            })
        }
    }

    private fun setupBottomSheetBehavior() {
        bottomSheetDialog.setOnShowListener { dialog ->
            val bottomSheet =
                (dialog as BottomSheetDialog).findViewById<View>(
                    MaterialR.id.design_bottom_sheet,
                ) as FrameLayout?

            bottomSheet?.let { sheet ->
                DynamicColorUtils.applyBottomSheetSurface(dialog)
                BottomSheetBehavior.from(sheet).apply {
                    state = BottomSheetBehavior.STATE_EXPANDED
                    skipCollapsed = true
                    isFitToContents = true
                    isHideable = true
                }
            }
        }
    }

    private fun bindCurrentValue() {
        binding.touchAreaOffsetSlider.value = normalizedInitialValue
    }

    private fun normalize(value: Float): Float {
        if (stepSize <= 0f) return value.coerceIn(valueFrom, valueTo)
        val steps = ((value - valueFrom) / stepSize).roundToInt()
        return (valueFrom + steps * stepSize).coerceIn(valueFrom, valueTo)
    }
}
