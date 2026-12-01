package io.github.lumiagg.gestureevo.settings

import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_BACKGROUND_BLUR
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_SYSTEM_DRAG_BLUR
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_CARD_BACKGROUND_BLUR
import io.github.lumiagg.gestureevo.databinding.BottomSheetAppIconOverrideBinding
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.ActivityAppearanceSettingsBinding
import io.github.lumiagg.gestureevo.db.APPModel
import io.github.lumiagg.gestureevo.settings.ui.DefaultSelectAPPBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.SelectAPPCallBack
import io.github.lumiagg.gestureevo.settings.ui.showColorPickerDialog
import io.github.lumiagg.gestureevo.settings.ui.showEditTextBottomSheet
import io.github.lumiagg.gestureevo.sideappindex.SideAppIndexAppearance
import io.github.lumiagg.gestureevo.settings.ui.SettingsNavRow
import io.github.lumiagg.gestureevo.settings.ui.SettingsSliderBottomSheet
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import io.github.lumiagg.gestureevo.utils.ToastHelper
import io.github.lumiagg.gestureevo.utils.app.appDisplayName
import io.github.lumiagg.gestureevo.utils.icon.IconHelper
import io.github.lumiagg.gestureevo.utils.icon.IconPackRepository
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveBooleanKeys
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import java.io.IOException

class AppearanceSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppearanceSettingsBinding
    private var pendingOverridePackage: APPModel? = null

    private data class ColorSchemeOption(
        val key: String,
        @StringRes val labelRes: Int = 0,
        val label: String? = null,
        val savedId: String? = null,
    )

    private val fixedColorSchemeOptions = listOf(
        ColorSchemeOption("system", R.string.appearance_settings_color_scheme_system),
        ColorSchemeOption("magicos_11_2", R.string.appearance_settings_color_scheme_magicos_11_2),
        ColorSchemeOption("magicos_11_4", R.string.appearance_settings_color_scheme_magicos_11_4),
        ColorSchemeOption(CUSTOM_SCHEME_KEY, R.string.appearance_settings_color_scheme_custom),
    )

    companion object {
        const val KEY_APP_LANGUAGE = "key_app_language"
        const val KEY_ICON_PACK = "key_icon_pack"
        const val KEY_ICON_IMAGE_ROUND_PERCENT = "key_global_icon_image_round_percent"
        const val KEY_APP_ICON_OVERRIDES = "key_app_icon_overrides"
        const val KEY_DYNAMIC_COLOR_CUSTOM_SEED = "key_dynamic_color_custom_seed"
        const val KEY_DYNAMIC_COLOR_CUSTOM_SCHEMES = "key_dynamic_color_custom_schemes"
        private const val CUSTOM_SCHEME_KEY = "custom"
        const val KEY_WHEEL_BACKGROUND_COLOR = "key_wheel_background_color"
        const val KEY_WHEEL_BACKGROUND_BLUR = "key_wheel_background_blur"
        const val KEY_SEARCH_BACKGROUND_COLOR = "key_search_background_color"
        const val KEY_SEARCH_BACKGROUND_BLUR = "key_search_background_blur"
        const val KEY_SEARCH_CARD_BACKGROUND_BLUR = "key_search_card_background_blur"
        const val KEY_PIN_POOL_BACKGROUND_BLUR = "key_pin_pool_background_blur"
        const val KEY_PIN_POOL_CARD_BACKGROUND_BLUR = "key_pin_pool_card_background_blur"
        const val KEY_SCREEN_CONTENT_BACKGROUND_BLUR = "key_screen_content_background_blur"
        const val KEY_SCREEN_CONTENT_CARD_BACKGROUND_BLUR = "key_screen_content_card_background_blur"
        const val KEY_DYNAMIC_COLOR_SCHEME = "key_dynamic_color_scheme"
        const val DEFAULT_COLOR_SCHEME_KEY = "magicos_11_2"
        const val KEY_POINTER_COLOR = "key_pointer_color"
        const val KEY_POINTER_SHAPE = "key_pointer_shape"
        const val KEY_POINTER_SIZE = "key_pointer_size"
        const val KEY_POINTER_TOUCH_AREA_OFFSET_DP = "key_pointer_touch_area_offset_dp"
        const val KEY_MOUSE_PAD_BUTTON_BACKGROUND_ALPHA = "key_mouse_pad_button_background_alpha"
        const val KEY_MOUSE_PAD_BUTTON_TEXT_ALPHA = "key_mouse_pad_button_text_alpha"
        const val KEY_POINTER_CLICK_FEEDBACK = "key_pointer_click_feedback"

        /** Single source of truth for the pointer shape keys and size range. */
        const val POINTER_SHAPE_DOT = "dot"
        const val POINTER_SHAPE_SMALL_DOT = "small_dot"
        const val POINTER_SHAPE_CROSS = "cross"
        const val POINTER_SHAPE_ARROW = "arrow"
        val POINTER_SHAPE_KEYS = listOf(
            POINTER_SHAPE_DOT,
            POINTER_SHAPE_SMALL_DOT,
            POINTER_SHAPE_CROSS,
            POINTER_SHAPE_ARROW
        )
        const val POINTER_SIZE_DEFAULT = 30
        const val POINTER_SIZE_MIN = 16
        const val POINTER_SIZE_MAX = 48
        const val DEFAULT_MOUSE_PAD_BUTTON_BACKGROUND_ALPHA = 15
        const val DEFAULT_MOUSE_PAD_BUTTON_TEXT_ALPHA = 95
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAppearanceSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        savedInstanceState?.getString("pending_icon_override_package")?.let {
            pendingOverridePackage = APPModel("", it)
        }

        setupToolbar()
        lifecycleScope.launch {
            initializeViews()
            setupListeners()
            setupBlurControls()
            setupSideAppIndexAlphaControls()
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.toolbar.title = getString(R.string.appearance_settings_title)
    }

    private suspend fun initializeViews() {
        setupDynamicColorSchemeDropdown()
        refreshCustomColorSwatch()
        setupCustomColorRow()
        setupSaveCustomColorRow()
        val savedPercent = settingsStore.readKey(KEY_ICON_IMAGE_ROUND_PERCENT, 0f)
            .coerceIn(0f, 1f)
        updateIconImageRoundPercentText((savedPercent * 100).roundToInt())
        binding.iconImageRoundPercentRow.setOnClickListener {
            lifecycleScope.launch {
                val currentPercent = (
                    settingsStore.readKey(KEY_ICON_IMAGE_ROUND_PERCENT, 0f)
                        .coerceIn(0f, 1f) * 100
                ).roundToInt()
                SettingsSliderBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    titleRes = R.string.appearance_settings_global_icon_corner,
                    initialValue = currentPercent.toFloat(),
                    valueFrom = 0f,
                    valueTo = 100f,
                    stepSize = 1f,
                    formatValue = { value ->
                        getString(R.string.display_percent, value.roundToInt())
                    },
                ) { value ->
                    lifecycleScope.launch {
                        val percent = value.roundToInt().coerceIn(0, 100)
                        val fraction = percent / 100f
                        settingsStore.saveKey(KEY_ICON_IMAGE_ROUND_PERCENT, fraction)
                        IconHelper.iconImageRoundPercent = fraction
                        updateIconImageRoundPercentText(percent)
                    }
                }.show()
            }
        }
        setupIconPackDropdown()
        setupLanguageDropdown()
        setupPointerAppearanceViews()
        refreshColorSwatches()
    }

    private suspend fun setupPointerAppearanceViews() {
        val labels = listOf(
            getString(R.string.appearance_settings_pointer_shape_dot),
            getString(R.string.appearance_settings_pointer_shape_small_dot),
            getString(R.string.appearance_settings_pointer_shape_cross),
            getString(R.string.appearance_settings_pointer_shape_arrow),
        )
        val keys = POINTER_SHAPE_KEYS
        binding.pointerShapeChoice.apply {
            setOptions(labels)
            val savedKey = settingsStore.readKey(KEY_POINTER_SHAPE, POINTER_SHAPE_DOT)
            val index = keys.indexOf(savedKey).takeIf { it >= 0 } ?: 0
            setSelection(index)
            setOnChoiceListener { position ->
                lifecycleScope.launch {
                    settingsStore.saveKey(KEY_POINTER_SHAPE, keys[position])
                }
            }
        }

        val initialOffset = settingsStore.readKey(KEY_POINTER_TOUCH_AREA_OFFSET_DP, 0)
            .coerceIn(-150, 150)
        updatePointerTouchAreaOffsetText(initialOffset)
        binding.pointerTouchAreaOffsetRow.setOnClickListener {
            lifecycleScope.launch {
                val currentOffset = settingsStore.readKey(KEY_POINTER_TOUCH_AREA_OFFSET_DP, 0)
                    .coerceIn(-150, 150)
                SettingsSliderBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    titleRes = R.string.inspire_settings_pointer_touch_area_offset,
                    initialValue = currentOffset.toFloat(),
                    valueFrom = -150f,
                    valueTo = 150f,
                    stepSize = 1f,
                    formatValue = { value ->
                        getString(
                            R.string.inspire_settings_pointer_touch_area_offset_dp,
                            value.toInt(),
                        )
                    },
                ) { value ->
                    lifecycleScope.launch {
                        val offset = value.toInt().coerceIn(-150, 150)
                        settingsStore.saveKey(KEY_POINTER_TOUCH_AREA_OFFSET_DP, offset)
                        updatePointerTouchAreaOffsetText(offset)
                    }
                }.show()
            }
        }

        val savedSize = settingsStore.readKey(KEY_POINTER_SIZE, POINTER_SIZE_DEFAULT)
            .coerceIn(POINTER_SIZE_MIN, POINTER_SIZE_MAX)
        binding.selectedPointerSizeText.text = "${savedSize}dp"
        binding.pointerSizeRow.setOnClickListener {
            lifecycleScope.launch {
                val currentSize = settingsStore.readKey(KEY_POINTER_SIZE, POINTER_SIZE_DEFAULT)
                    .coerceIn(POINTER_SIZE_MIN, POINTER_SIZE_MAX)
                SettingsSliderBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    titleRes = R.string.appearance_settings_pointer_size,
                    initialValue = currentSize.toFloat(),
                    valueFrom = POINTER_SIZE_MIN.toFloat(),
                    valueTo = POINTER_SIZE_MAX.toFloat(),
                    stepSize = 1f,
                    formatValue = { value -> "${value.toInt()}dp" },
                ) { value ->
                    lifecycleScope.launch {
                        val size = value.toInt().coerceIn(POINTER_SIZE_MIN, POINTER_SIZE_MAX)
                        settingsStore.saveKey(KEY_POINTER_SIZE, size)
                        binding.selectedPointerSizeText.text = "${size}dp"
                    }
                }.show()
            }
        }

        setupMousePadButtonAlphaRow(
            binding.mousePadButtonBackgroundAlphaRow,
            binding.selectedMousePadButtonBackgroundAlphaText,
            R.string.appearance_settings_mouse_pad_button_background_alpha,
            KEY_MOUSE_PAD_BUTTON_BACKGROUND_ALPHA,
            DEFAULT_MOUSE_PAD_BUTTON_BACKGROUND_ALPHA,
        )
        setupMousePadButtonAlphaRow(
            binding.mousePadButtonTextAlphaRow,
            binding.selectedMousePadButtonTextAlphaText,
            R.string.appearance_settings_mouse_pad_button_text_alpha,
            KEY_MOUSE_PAD_BUTTON_TEXT_ALPHA,
            DEFAULT_MOUSE_PAD_BUTTON_TEXT_ALPHA,
        )

        binding.pointerClickFeedbackSwitch.isChecked =
            settingsStore.readKey(KEY_POINTER_CLICK_FEEDBACK, true)
        binding.pointerClickFeedbackSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                settingsStore.saveKey(KEY_POINTER_CLICK_FEEDBACK, isChecked)
            }
        }
    }

    private suspend fun refreshColorSwatches() {
        binding.wheelColorBtn.setSwatchColor(resolveWheelBackgroundColor())
        binding.searchColorBtn.setSwatchColor(resolveSearchBackgroundColor())
        val pointer = settingsStore.readKey(KEY_POINTER_COLOR, 0)
        binding.pointerColorBtn.setSwatchColor(
            if (pointer == 0) DynamicColorUtils.primaryColor else pointer
        )
    }

    private fun setupListeners() {
        binding.wheelColorBtn.setOnClickListener {
            lifecycleScope.launch {
                val initialColor = resolveWheelBackgroundColor()
                showColorPickerDialog(
                    activity = this@AppearanceSettingsActivity,
                    initialColor = initialColor,
                    enableAlpha = true,
                    onColorSelected = { color ->
                        lifecycleScope.launch {
                            settingsStore.saveKey(KEY_WHEEL_BACKGROUND_COLOR, color)
                            refreshColorSwatches()
                        }
                    },
                    onColorPreview = { }
                )
            }
        }
        binding.wheelColorBtn.setOnLongClickListener {
            lifecycleScope.launch {
                settingsStore.saveKey(KEY_WHEEL_BACKGROUND_COLOR, 0)
                refreshColorSwatches()
            }
            true
        }

        binding.searchColorBtn.setOnClickListener {
            lifecycleScope.launch {
                val initialColor = resolveSearchBackgroundColor()
                showColorPickerDialog(
                    activity = this@AppearanceSettingsActivity,
                    initialColor = initialColor,
                    enableAlpha = true,
                    onColorSelected = { color ->
                        lifecycleScope.launch {
                            settingsStore.saveKey(KEY_SEARCH_BACKGROUND_COLOR, color)
                            refreshColorSwatches()
                        }
                    },
                    onColorPreview = { }
                )
            }
        }
        binding.searchColorBtn.setOnLongClickListener {
            lifecycleScope.launch {
                settingsStore.saveKey(KEY_SEARCH_BACKGROUND_COLOR, 0)
                refreshColorSwatches()
            }
            true
        }

        binding.appIconOverrideButton.setOnClickListener {
            showAppIconOverrideFlow()
        }

        binding.pointerColorBtn.setOnClickListener {
            lifecycleScope.launch {
                val savedColor = settingsStore.readKey(KEY_POINTER_COLOR, 0)
                val initialColor =
                    if (savedColor == 0) DynamicColorUtils.primaryColor else savedColor
                showColorPickerDialog(
                    activity = this@AppearanceSettingsActivity,
                    initialColor = initialColor,
                    enableAlpha = true,
                    onColorSelected = { color ->
                        lifecycleScope.launch {
                            settingsStore.saveKey(KEY_POINTER_COLOR, color)
                            refreshColorSwatches()
                        }
                    },
                    onColorPreview = { /* Real-time preview (optional) */ }
                )
            }
        }

        binding.pointerColorBtn.setOnLongClickListener {
            lifecycleScope.launch {
                settingsStore.saveKey(KEY_POINTER_COLOR, 0)
                refreshColorSwatches()
            }
            true
        }
    }

    private fun setupBlurControls() {
        val backgroundSwitches = mapOf(
            KEY_WHEEL_BACKGROUND_BLUR to binding.wheelBackgroundBlurSwitch,
            KEY_SEARCH_BACKGROUND_BLUR to binding.searchBackgroundBlurSwitch,
            SideAppIndexAppearance.BACKGROUND_BLUR to binding.sideAppIndexBackgroundBlurSwitch,
            KEY_PIN_POOL_BACKGROUND_BLUR to binding.pinPoolBackgroundBlurSwitch,
            KEY_SCREEN_CONTENT_BACKGROUND_BLUR to binding.screenContentBackgroundBlurSwitch,
            KEY_EXTERNAL_DROP_BACKGROUND_BLUR to binding.externalDropBackgroundBlurSwitch,
        )
        val cardSwitches = mapOf(
            KEY_SEARCH_CARD_BACKGROUND_BLUR to binding.searchCardBackgroundBlurSwitch,
            SideAppIndexAppearance.CARD_BLUR to binding.sideAppIndexCardBlurSwitch,
            KEY_PIN_POOL_CARD_BACKGROUND_BLUR to binding.pinPoolCardBackgroundBlurSwitch,
            KEY_SCREEN_CONTENT_CARD_BACKGROUND_BLUR to binding.screenContentCardBackgroundBlurSwitch,
            KEY_EXTERNAL_DROP_CARD_BACKGROUND_BLUR to binding.externalDropCardBackgroundBlurSwitch,
        )
        val switches: Map<String, CompoundButton> = backgroundSwitches + cardSwitches +
            (KEY_EXTERNAL_DROP_SYSTEM_DRAG_BLUR to binding.externalDropSystemDragBlurSwitch)
        switches.forEach { (key, switch) ->
            switch.setOnClickListener {
                val enabled = switch.isChecked
                lifecycleScope.launch { settingsStore.saveKey(key, enabled) }
            }
        }
        lifecycleScope.launch {
            settingsStore.data.collect { preferences ->
                switches.forEach { (key, switch) ->
                    switch.isChecked = preferences.readKey(key, key == KEY_EXTERNAL_DROP_SYSTEM_DRAG_BLUR)
                }
                binding.externalDropSystemDragBlurRow.visibility =
                    if (binding.externalDropBackgroundBlurSwitch.isChecked) View.VISIBLE else View.GONE

            }
        }
    }

    private suspend fun setupSideAppIndexAlphaControls() {
        val initialAlpha = settingsStore.readKey(
            SideAppIndexAppearance.LETTER_BACKGROUND_ALPHA,
            SideAppIndexAppearance.DEFAULT_ALPHA,
        ).coerceIn(SideAppIndexAppearance.MIN_ALPHA, SideAppIndexAppearance.MAX_ALPHA)
        updateSideAppIndexLetterAlphaText(initialAlpha)

        binding.sideAppIndexLetterAlphaRow.setOnClickListener {
            lifecycleScope.launch {
                val currentAlpha = settingsStore.readKey(
                    SideAppIndexAppearance.LETTER_BACKGROUND_ALPHA,
                    SideAppIndexAppearance.DEFAULT_ALPHA,
                ).coerceIn(SideAppIndexAppearance.MIN_ALPHA, SideAppIndexAppearance.MAX_ALPHA)
                SettingsSliderBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    titleRes = R.string.side_app_index_letter_alpha,
                    initialValue = currentAlpha.toFloat(),
                    valueFrom = SideAppIndexAppearance.MIN_ALPHA.toFloat(),
                    valueTo = SideAppIndexAppearance.MAX_ALPHA.toFloat(),
                    stepSize = 1f,
                    formatValue = { value ->
                        getString(R.string.side_app_index_alpha_percent, value.roundToInt())
                    },
                ) { value ->
                    lifecycleScope.launch {
                        val alpha = value.roundToInt()
                            .coerceIn(SideAppIndexAppearance.MIN_ALPHA, SideAppIndexAppearance.MAX_ALPHA)
                        settingsStore.saveKey(SideAppIndexAppearance.LETTER_BACKGROUND_ALPHA, alpha)
                        updateSideAppIndexLetterAlphaText(alpha)
                    }
                }.show()
            }
        }

        lifecycleScope.launch {
            settingsStore.data.collect { preferences ->
                val alpha = preferences.readKey(
                    SideAppIndexAppearance.LETTER_BACKGROUND_ALPHA,
                    SideAppIndexAppearance.DEFAULT_ALPHA,
                ).coerceIn(SideAppIndexAppearance.MIN_ALPHA, SideAppIndexAppearance.MAX_ALPHA)
                updateSideAppIndexLetterAlphaText(alpha)
            }
        }
    }

    private fun updateSideAppIndexLetterAlphaText(alpha: Int) {
        binding.selectedSideAppIndexLetterAlphaText.text =
            getString(R.string.side_app_index_alpha_percent, alpha)
    }

    private suspend fun resolveWheelBackgroundColor(): Int {
        val savedColor = settingsStore.readKey(KEY_WHEEL_BACKGROUND_COLOR, 0)
        if (savedColor != 0) return savedColor
        DynamicColorUtils.refreshSurfaceColors(applicationContext)
        return DynamicColorUtils.surfaceContainerHighestColor
    }

    private suspend fun resolveSearchBackgroundColor(): Int {
        val savedColor = settingsStore.readKey(KEY_SEARCH_BACKGROUND_COLOR, 0)
        if (savedColor != 0) return savedColor
        DynamicColorUtils.refreshSurfaceColors(applicationContext)
        return DynamicColorUtils.surfaceContainerHighestColor
    }

    private suspend fun setupIconPackDropdown() {
        val itemsPkg = IconPackRepository(applicationContext).availablePackageNames().toMutableList()
        val itemsName = ArrayList(itemsPkg.map { appDisplayName(applicationContext, it) ?: it })
        itemsPkg.add("")
        itemsName.add(getString(R.string.appearance_settings_icon_pack_none))
        binding.iconPackChoice.apply {
            setOptions(itemsName)
            val oldPack = settingsStore.readKey(KEY_ICON_PACK, "")
            val index = itemsPkg.indexOf(oldPack)
            if (index >= 0) {
                setSelection(index)
            } else {
                setStatus(appDisplayName(applicationContext, oldPack) ?: oldPack)
            }

            setOnChoiceListener { position ->
                lifecycleScope.launch {
                    settingsStore.saveKey(KEY_ICON_PACK, itemsPkg[position])
                    IconHelper.initIconConfig(applicationContext, itemsPkg[position])
                }
            }
        }
    }

    private suspend fun setupLanguageDropdown() {
        val labels = listOf(
            getString(R.string.appearance_settings_language_follow_system),
            getString(R.string.appearance_settings_language_chinese),
            getString(R.string.appearance_settings_language_english)
        )
        val tags = listOf("", "zh-CN", "en")
        binding.languageChoice.apply {
            setOptions(labels)
            val savedTag = settingsStore.readKey(KEY_APP_LANGUAGE, "")
            val index = tags.indexOf(savedTag).takeIf { it >= 0 } ?: 0
            setSelection(index)
            setOnChoiceListener { position ->
                val tag = tags[position]
                lifecycleScope.launch {
                    settingsStore.saveKey(KEY_APP_LANGUAGE, tag)
                    val locales = if (tag.isEmpty()) {
                        LocaleListCompat.getEmptyLocaleList()
                    } else {
                        LocaleListCompat.forLanguageTags(tag)
                    }
                    AppCompatDelegate.setApplicationLocales(locales)
                }
            }
        }
    }

    private suspend fun setupDynamicColorSchemeDropdown() {
        DynamicColorUtils.loadSavedCustomSchemes(applicationContext)
        val options = buildColorSchemeOptions()
        binding.dynamicColorSchemeChoice.apply {
            setOptions(options.map(::colorSchemeOptionLabel))
            val savedKey = settingsStore.readKey(
                KEY_DYNAMIC_COLOR_SCHEME,
                DEFAULT_COLOR_SCHEME_KEY,
            )
            val initialKey = if (options.any { it.key == savedKey }) {
                savedKey
            } else {
                DEFAULT_COLOR_SCHEME_KEY
            }
            val index = options.indexOfFirst { it.key == initialKey }.takeIf { it >= 0 } ?: 0
            setSelection(index)
            updateCustomColorRowVisibility(initialKey)
            setOnChoiceListener { position ->
                lifecycleScope.launch {
                    val key = options.getOrNull(position)?.key ?: DEFAULT_COLOR_SCHEME_KEY
                    settingsStore.saveKey(KEY_DYNAMIC_COLOR_SCHEME, key)
                    DynamicColorUtils.updateDynamicColorScheme(applicationContext, key)
                    updateCustomColorRowVisibility(key)
                    if (key == CUSTOM_SCHEME_KEY) refreshCustomColorSwatch()
                }
            }
            setOnChoiceLongClickListener { position ->
                options.getOrNull(position)?.savedId?.let { id ->
                    showSavedColorSchemeActions(id)
                }
            }
        }
    }

    private fun buildColorSchemeOptions(): List<ColorSchemeOption> {
        val saved = DynamicColorUtils.customSchemes
        if (saved.isEmpty()) return fixedColorSchemeOptions
        val customIndex = fixedColorSchemeOptions.indexOfFirst { it.key == CUSTOM_SCHEME_KEY }
        if (customIndex < 0) return fixedColorSchemeOptions
        return buildList {
            addAll(fixedColorSchemeOptions.take(customIndex + 1))
            saved.forEach {
                add(ColorSchemeOption(
                    key = DynamicColorUtils.customSchemeKey(it.id),
                    label = it.name,
                    savedId = it.id,
                ))
            }
            addAll(fixedColorSchemeOptions.drop(customIndex + 1))
        }
    }

    private fun colorSchemeOptionLabel(option: ColorSchemeOption): String =
        option.label ?: getString(option.labelRes)

    private fun updateCustomColorRowVisibility(schemeKey: String) {
        val isNewCustom = schemeKey == CUSTOM_SCHEME_KEY
        binding.customColorRow.visibility = if (isNewCustom) View.VISIBLE else View.GONE
        binding.saveCustomColorRow.visibility = if (isNewCustom) View.VISIBLE else View.GONE
    }

    private suspend fun refreshCustomColorSwatch() {
        binding.customColorRow.setSwatchColor(resolveCustomSeed())
    }

    private fun setupCustomColorRow() {
        binding.customColorRow.setOnClickListener {
            lifecycleScope.launch {
                showColorPickerDialog(
                    activity = this@AppearanceSettingsActivity,
                    initialColor = resolveCustomSeed(),
                    enableAlpha = false,
                    onColorSelected = { color ->
                        lifecycleScope.launch {
                            val opaque = DynamicColorUtils.normalizeCustomSeed(color)
                            settingsStore.saveKey(KEY_DYNAMIC_COLOR_CUSTOM_SEED, opaque)
                            DynamicColorUtils.updateCustomColorSeed(applicationContext, opaque)
                            binding.customColorRow.setSwatchColor(opaque)
                        }
                    },
                    onColorPreview = { }
                )
            }
        }
    }

    private fun showSavedColorSchemeActions(id: String) {
        val scheme = DynamicColorUtils.customSchemes.firstOrNull { it.id == id } ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(scheme.name)
            .setItems(
                arrayOf<CharSequence>(
                    getString(R.string.appearance_settings_saved_color_rename),
                    getString(R.string.appearance_settings_saved_color_delete),
                ),
            ) { _, which ->
                when (which) {
                    0 -> showRenameSavedColorScheme(id)
                    1 -> confirmDeleteSavedColorScheme(id)
                }
            }
            .setNegativeButton(R.string.edit_bottomsheet_cancel, null)
            .show()
    }

    private fun showRenameSavedColorScheme(id: String) {
        val scheme = DynamicColorUtils.customSchemes.firstOrNull { it.id == id } ?: return
        showEditTextBottomSheet(
            activity = this,
            coroutineScope = lifecycleScope,
            title = getString(R.string.appearance_settings_saved_color_rename),
            hint = getString(R.string.appearance_settings_save_custom_color_hint),
            defaultText = scheme.name,
            onConfirm = { input ->
                val name = input.trim()
                if (name.isEmpty()) {
                    ToastHelper.showInUIThread(
                        this,
                        getString(R.string.appearance_settings_save_custom_color_empty),
                    )
                    return@showEditTextBottomSheet
                }
                val duplicate = DynamicColorUtils.findCustomSchemeByName(name)
                if (duplicate != null && duplicate.id != id) {
                    ToastHelper.showInUIThread(
                        this,
                        getString(R.string.appearance_settings_saved_color_name_exists),
                    )
                    return@showEditTextBottomSheet
                }
                lifecycleScope.launch {
                    if (DynamicColorUtils.renameCustomColorScheme(applicationContext, id, name)) {
                        setupDynamicColorSchemeDropdown()
                        ToastHelper.showInUIThread(
                            this@AppearanceSettingsActivity,
                            getString(
                                R.string.appearance_settings_saved_color_renamed,
                                name,
                            ),
                        )
                    }
                }
            },
        )
    }

    private fun confirmDeleteSavedColorScheme(id: String) {
        val scheme = DynamicColorUtils.customSchemes.firstOrNull { it.id == id } ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.appearance_settings_saved_color_delete_title)
            .setMessage(
                getString(
                    R.string.appearance_settings_saved_color_delete_message,
                    scheme.name,
                ),
            )
            .setNegativeButton(R.string.edit_bottomsheet_cancel, null)
            .setPositiveButton(R.string.edit_bottomsheet_delete) { _, _ ->
                lifecycleScope.launch {
                    val removed = DynamicColorUtils.deleteCustomColorScheme(applicationContext, id)
                    if (removed != null) {
                        val key = DynamicColorUtils.customSchemeKey(removed.id)
                        if (settingsStore.readKey(KEY_DYNAMIC_COLOR_SCHEME, "") == key) {
                            settingsStore.saveKey(KEY_DYNAMIC_COLOR_SCHEME, CUSTOM_SCHEME_KEY)
                            DynamicColorUtils.updateDynamicColorScheme(
                                applicationContext,
                                CUSTOM_SCHEME_KEY,
                            )
                            refreshCustomColorSwatch()
                        }
                        setupDynamicColorSchemeDropdown()
                        ToastHelper.showInUIThread(
                            this@AppearanceSettingsActivity,
                            getString(
                                R.string.appearance_settings_saved_color_deleted,
                                removed.name,
                            ),
                        )
                    }
                }
            }
            .show()
    }

    private fun setupSaveCustomColorRow() {
        binding.saveCustomColorRow.setOnClickListener {
            lifecycleScope.launch {
                val seed = resolveCustomSeed()
                showEditTextBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    coroutineScope = lifecycleScope,
                    title = getString(R.string.appearance_settings_save_custom_color_title),
                    hint = getString(R.string.appearance_settings_save_custom_color_hint),
                    onConfirm = { input ->
                        val name = input.trim()
                        if (name.isEmpty()) {
                            ToastHelper.showInUIThread(
                                this@AppearanceSettingsActivity,
                                getString(R.string.appearance_settings_save_custom_color_empty),
                            )
                            return@showEditTextBottomSheet
                        }
                        lifecycleScope.launch {
                            val result = DynamicColorUtils.saveCustomColorScheme(
                                applicationContext,
                                name,
                                seed,
                            )
                            val saved = result.scheme
                            val key = DynamicColorUtils.customSchemeKey(saved.id)
                            settingsStore.saveKey(KEY_DYNAMIC_COLOR_SCHEME, key)
                            DynamicColorUtils.updateDynamicColorScheme(applicationContext, key)
                            setupDynamicColorSchemeDropdown()
                            ToastHelper.showInUIThread(
                                this@AppearanceSettingsActivity,
                                getString(
                                    if (result.overwritten) {
                                        R.string.appearance_settings_save_custom_color_overwritten
                                    } else {
                                        R.string.appearance_settings_save_custom_color_saved
                                    },
                                    saved.name,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }

    private suspend fun resolveCustomSeed(): Int =
        DynamicColorUtils.normalizeCustomSeed(
            settingsStore.readKey(
                KEY_DYNAMIC_COLOR_CUSTOM_SEED,
                DynamicColorUtils.defaultCustomSeed,
            )
        )

    private fun showAppIconOverrideFlow() {
        DefaultSelectAPPBottomSheet(this, lifecycleScope, object : SelectAPPCallBack {
            override fun selectCompleted(model: APPModel) {
                pendingOverridePackage = model
                showAppIconOverrideOptions(model)
            }
        }).show()
    }

    private fun showAppIconOverrideOptions(model: APPModel) {
        val bottomSheet =
            BottomSheetDialog(this, R.style.ThemeOverlay_BottomSheetDialog_Scrollable)
        val bottomSheetView = BottomSheetAppIconOverrideBinding.inflate(layoutInflater).root

        bottomSheetView.findViewById<TextView>(R.id.target_app_name).text = model.name
        bottomSheetView.findViewById<TextView>(R.id.target_app_pkg).text = model.pkgName

        bottomSheetView.findViewById<View>(R.id.select_gallery)
            .setOnClickListener {
                bottomSheet.dismiss()
                selectOverrideImageLauncher.launch(IconEditorRequest())
            }

        bottomSheetView.findViewById<View>(R.id.select_app_icon)
            .setOnClickListener {
                bottomSheet.dismiss()
                DefaultSelectAPPBottomSheet(this, lifecycleScope, object : SelectAPPCallBack {
                    override fun selectCompleted(source: APPModel) {
                        pendingOverridePackage = model
                        selectOverrideImageLauncher.launch(IconEditorRequest(appPackage = source.pkgName))
                    }
                }).show()
            }

        bottomSheetView.findViewById<View>(R.id.clear_override)
            .setOnClickListener {
                bottomSheet.dismiss()
                lifecycleScope.launch {
                    IconHelper.setAppIconOverride(applicationContext, model.pkgName, null)
                    ToastHelper.showInUIThread(
                        applicationContext,
                        R.string.appearance_settings_icon_override_cleared
                    )
                }
            }

        bottomSheet.setContentView(bottomSheetView)
        bottomSheet.show()
    }

    private val selectOverrideImageLauncher = registerForActivityResult(IconEditorContract()) { path ->
        val target = pendingOverridePackage
        pendingOverridePackage = null
        if (path != null && target != null) lifecycleScope.launch {
            try {
                IconHelper.setAppIconOverride(applicationContext, target.pkgName, path)
                ToastHelper.showInUIThread(applicationContext, R.string.appearance_settings_icon_override_saved)
            } catch (_: IOException) {
                ToastHelper.showInUIThread(applicationContext, R.string.appearance_settings_icon_override_failed)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_icon_override_package", pendingOverridePackage?.pkgName)
        super.onSaveInstanceState(outState)
    }

    private suspend fun setupMousePadButtonAlphaRow(
        row: SettingsNavRow,
        valueView: TextView,
        @StringRes titleRes: Int,
        key: String,
        defaultValue: Int,
    ) {
        val initial = settingsStore.readKey(key, defaultValue).coerceIn(0, 100)
        valueView.text = getString(R.string.display_percent, initial)
        row.setOnClickListener {
            lifecycleScope.launch {
                val current = settingsStore.readKey(key, defaultValue).coerceIn(0, 100)
                SettingsSliderBottomSheet(
                    activity = this@AppearanceSettingsActivity,
                    titleRes = titleRes,
                    initialValue = current.toFloat(),
                    valueFrom = 0f,
                    valueTo = 100f,
                    stepSize = 1f,
                    formatValue = { value -> getString(R.string.display_percent, value.toInt()) },
                ) { value ->
                    lifecycleScope.launch {
                        val percent = value.toInt().coerceIn(0, 100)
                        settingsStore.saveKey(key, percent)
                        valueView.text = getString(R.string.display_percent, percent)
                    }
                }.show()
            }
        }
    }

    private fun updateIconImageRoundPercentText(percent: Int) {
        binding.selectedIconImageRoundPercentText.text =
            getString(R.string.display_percent, percent.coerceIn(0, 100))
    }

    private fun updatePointerTouchAreaOffsetText(offsetDp: Int) {
        binding.selectedPointerTouchAreaOffsetText.text = getString(
            R.string.inspire_settings_pointer_touch_area_offset_dp,
            offsetDp.coerceIn(-150, 150),
        )
    }

}
