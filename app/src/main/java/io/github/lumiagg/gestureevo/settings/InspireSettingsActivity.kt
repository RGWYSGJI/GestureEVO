package io.github.lumiagg.gestureevo.settings

import android.content.Intent
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_ENABLED
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_POSITION
import io.github.lumiagg.gestureevo.drop.DropPreferences.EXTERNAL_DROP_POSITION_BOTTOM
import io.github.lumiagg.gestureevo.drop.DropPreferences.EXTERNAL_DROP_POSITION_LEFT
import io.github.lumiagg.gestureevo.drop.DropPreferences.EXTERNAL_DROP_POSITION_RIGHT
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_SHOW_ENGINES
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_SIDEBAR_MAX_COLUMNS
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_SIDEBAR_MAX_HEIGHT_PERCENT
import io.github.lumiagg.gestureevo.drop.DropPreferences.KEY_EXTERNAL_DROP_SIDEBAR_FILL_PRIORITY
import io.github.lumiagg.gestureevo.drop.DropPreferences.EXTERNAL_DROP_FILL_HEIGHT
import io.github.lumiagg.gestureevo.drop.DropPreferences.EXTERNAL_DROP_FILL_COLUMNS
import android.os.Bundle
import android.view.View
import android.widget.CompoundButton
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.lumiagg.gestureevo.settings.ui.bindLinkRadarSwitch
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.link.LinkLauncher
import io.github.lumiagg.gestureevo.link.LinkRuleRepository
import io.github.lumiagg.gestureevo.databinding.ActivityInspireSettingsBinding
import io.github.lumiagg.gestureevo.db.APPModel
import io.github.lumiagg.gestureevo.db.getAPPDao
import io.github.lumiagg.gestureevo.settings.ui.BlackListSelectAPPBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.BlackListWithNoDBSelectAPPBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.DefaultSelectAPPBottomSheet
import io.github.lumiagg.gestureevo.sideappindex.SideAppIndexWhitelist
import io.github.lumiagg.gestureevo.settings.ui.SettingsNavRow
import io.github.lumiagg.gestureevo.settings.ui.SettingsSliderBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.SelectAPPCallBack
import io.github.lumiagg.gestureevo.settings.ui.SettingsChoiceRow
import io.github.lumiagg.gestureevo.settings.ui.showEditTextBottomSheet
import io.github.lumiagg.gestureevo.sideappindex.KEY_SIDE_APP_INDEX_REVERSE_LETTERS
import io.github.lumiagg.gestureevo.utils.ToastHelper
import io.github.lumiagg.gestureevo.utils.app.appDisplayName
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InspireSettingsActivity : AppCompatActivity() {
    private lateinit var binding: ActivityInspireSettingsBinding
    private var externalDropPosition = EXTERNAL_DROP_POSITION_BOTTOM

    private val notSelection: String
        get() = getString(R.string.inspire_settings_current_not_selected)
    private val clearSelection: String
        get() = getString(R.string.inspire_settings_clear_selection)
    private val evoImageEditorLabel: String
        get() = getString(R.string.inspire_settings_use_evo_image_editor)
    private val evoSearchLabel: String
        get() = getString(R.string.inspire_settings_use_evo_search)

    private data class WheelTuningRow(
        val key: String,
        @StringRes val titleRes: Int,
        @StringRes val formatRes: Int,
        val min: Int,
        val max: Int,
        val default: Int,
        val step: Float,
        val row: SettingsNavRow,
        val valueView: TextView,
    )

    private fun updateSideAppIndexWhitelistSummary() {
        val count = SideAppIndexWhitelist.current().size
        binding.selectedSideAppIndexWhitelistText.text = if (count == 0) {
            getString(R.string.side_app_index_whitelist_empty)
        } else {
            getString(R.string.side_app_index_whitelist_count, count)
        }
    }

    private fun showSideAppIndexWhitelistSelector() {
        val selected = SideAppIndexWhitelist.current().toMutableList()
        BlackListWithNoDBSelectAPPBottomSheet(
            this,
            lifecycleScope,
            object : BlackListWithNoDBSelectAPPBottomSheet.BlackListSelectAPPCallBack {
                override fun selectCompleted(blackList: List<String>) {
                    lifecycleScope.launch {
                        SideAppIndexWhitelist.save(applicationContext, blackList)
                        updateSideAppIndexWhitelistSummary()
                    }
                }
            },
            selected,
            whitelist = true,
        ).show()
    }

    companion object {
        // Preference keys
        const val KEY_OCR_PRIORITY = "inspire_ocr_priority"
        const val KEY_INSPIRE_DOUBLE_CHECK = "key_inspire_double_check"
        const val KEY_INSPIRE_HIGHLIGHT_SELECTION_TEXT = "key_inspire_highlight_selection_text"
        const val KEY_SCREEN_CONTENT_LINK_RADAR = "key_screen_content_link_radar"
        const val KEY_INSPIRE_SELECTION_VIBRATE = "key_inspire_selection_vibrate"
        const val KEY_INSPIRE_EDGE_BACK = "key_inspire_edge_back"
        const val KEY_INSPIRE_DELAY_REMOVE_IMAGE = "key_inspire_delay_remove_image"
        const val KEY_INSPIRE_SHOW_ENGINE = "key_inspire_show_engine"
        const val KEY_DEFAULT_IMAGE_TEXT_OVERLAY = "key_default_image_text_overlay"
        const val KEY_INSPIRE_STRONG_COPY = "key_inspire_strong_copy"
        const val KEY_TRANSLATION_APP = "key_translation_app"

        const val KEY_IMAGE_APP = "key_image_app"
        const val KEY_DEFAULT_SHARE_IMAGE_APP = "key_default_share_image_app"
        const val KEY_SEARCH_APP = "key_search_app"
        const val KEY_SEARCH_LINK = "key_search_link"

        const val KEY_ENABLE_POINTER_DRAG_MODE = "key_enable_pointer_drag_mode"
        const val KEY_POINTER_TOP_EDGE_PANELS = "key_pointer_top_edge_panels"
        const val KEY_MOUSE_ARROW_SPEED = "key_mouse_arrow_speed"
        const val KEY_MOUSE_WHEEL_SPEED = "key_mouse_wheel_speed"
        const val KEY_MOUSE_WHEEL_DEAD_ZONE_PERCENT = "key_mouse_wheel_dead_zone_percent"
        const val KEY_MOUSE_WHEEL_STEP_DISTANCE_DP = "key_mouse_wheel_step_distance_dp"
        const val KEY_MOUSE_WHEEL_SWIPE_DURATION_MS = "key_mouse_wheel_swipe_duration_ms"
        const val KEY_PIN_POOL_DISPLAY_MODE = "key_pin_pool_display_mode"
        const val KEY_PIN_POOL_LOCAL_RULE_EXTRACTION = "key_pin_pool_local_rule_extraction"
        const val DEFAULT_PIN_POOL_LOCAL_RULE_EXTRACTION = false
        const val KEY_PIN_POOL_SAVE_SCREEN_CONTENT_IMAGES =
            "key_pin_pool_save_screen_content_images"
        const val KEY_PIN_POOL_AUTO_COPY_IMAGE_TO_CLIPBOARD =
            "key_pin_pool_auto_copy_image_to_clipboard"
        const val DEFAULT_PIN_POOL_AUTO_COPY_IMAGE_TO_CLIPBOARD = false
        const val PIN_POOL_DISPLAY_MODE_FULLSCREEN = "fullscreen"
        const val PIN_POOL_DISPLAY_MODE_LEFT_SIDEBAR = "left_sidebar"
        const val PIN_POOL_DISPLAY_MODE_RIGHT_SIDEBAR = "right_sidebar"
        const val PIN_POOL_DISPLAY_MODE_FOLLOW_TRIGGER = "follow_trigger"
        const val PIN_POOL_DISPLAY_MODE_LEGACY_SIDEBAR = "sidebar"
        const val KEY_DEFAULT_SHARE_BEHAVIOR = "key_default_share_behavior"
//        const val KEY_POINTER_ICON_PATH = "key_pointer_icon_PATH"
    }


    override fun onResume() {
        super.onResume()
        refreshLinkRuleSummary()
    }

    private fun refreshLinkRuleSummary() {
        lifecycleScope.launch {
            val rules = withContext(Dispatchers.IO) {
                LinkRuleRepository.loadRules(this@InspireSettingsActivity)
            }
            binding.linkDistributionCard.setSummary(
                getString(
                    R.string.inspire_settings_link_distribution_summary_count,
                    rules.size,
                    rules.count { it.isEnabled },
                )
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityInspireSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar()
        binding.linkRuleManageRow.setOnClickListener {
            startActivity(Intent(this, LinkRuleSettingsActivity::class.java))
        }
        bindLinkRadarSwitch(binding.linkRadarSwitch)
        lifecycleScope.launch {
            binding.linkSmallWindowSwitch.isChecked = settingsStore.readKey(
                LinkLauncher.KEY_LINK_OPEN_IN_SMALL_WINDOW, false
            )
        }
        binding.linkSmallWindowSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                settingsStore.saveKey(LinkLauncher.KEY_LINK_OPEN_IN_SMALL_WINDOW, isChecked)
            }
        }
        bindLinkRadarSwitch(binding.pointerLinkRadarSwitch)

        lifecycleScope.launch {
            initializeViews()
            setupListeners()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                getAPPDao().observeSelectedPackages(APPModel.FLAG_ACCESSIBILITY_DISABLED).collect { packages ->
                    binding.accessibilityBlacklistCount.text = resources.getQuantityString(
                        R.plurals.accessibility_blacklist_count,
                        packages.size,
                        packages.size,
                    )
                }
            }
        }
    }

    private fun setupToolbar() {
        // Setup back button
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private suspend fun initializeViews() {
        binding.sideAppIndexReverseLettersSwitch.isChecked =
            settingsStore.readKey(KEY_SIDE_APP_INDEX_REVERSE_LETTERS, false)
        SideAppIndexWhitelist.load(applicationContext)
        updateSideAppIndexWhitelistSummary()
        // Initialize OCR-priority switch state
        val ocrPriority = settingsStore.readKey(KEY_OCR_PRIORITY, true)
        binding.ocrPrioritySwitch.isChecked = ocrPriority

        // Double confirmation
        binding.doubleCheckSwitch.isChecked = settingsStore.readKey(KEY_INSPIRE_DOUBLE_CHECK, false)
        binding.highlightSelectionTextSwitch.isChecked =
            settingsStore.readKey(KEY_INSPIRE_HIGHLIGHT_SELECTION_TEXT, true)
        updateHighlightSelectionTextVisibility(binding.doubleCheckSwitch.isChecked)

        // Vibrate on selection enter
        binding.selectionVibrateSwitch.isChecked =
            settingsStore.readKey(KEY_INSPIRE_SELECTION_VIBRATE, true)
        binding.edgeBackSwitch.isChecked = settingsStore.readKey(KEY_INSPIRE_EDGE_BACK, true)

        // Delayed deletion
        binding.delayRemoveImageSwitch.isChecked =
            settingsStore.readKey(KEY_INSPIRE_DELAY_REMOVE_IMAGE, false)

        // Display search engines
        binding.showEngineSwitch.isChecked = settingsStore.readKey(KEY_INSPIRE_SHOW_ENGINE, false)
        binding.defaultImageTextOverlaySwitch.isChecked =
            settingsStore.readKey(KEY_DEFAULT_IMAGE_TEXT_OVERLAY, false)
        binding.strongCopySwitch.isChecked = settingsStore.readKey(KEY_INSPIRE_STRONG_COPY, false)
        setupDetailChoices()
        binding.externalDropSwitch.isChecked = settingsStore.readKey(KEY_EXTERNAL_DROP_ENABLED, true)
        binding.externalDropEnginesSwitch.isChecked = settingsStore.readKey(KEY_EXTERNAL_DROP_SHOW_ENGINES, true)
        updateExternalDropSettingsEnabled()

        binding.screenContentLinkRadarSwitch.isChecked = settingsStore.readKey(KEY_SCREEN_CONTENT_LINK_RADAR, false)

        binding.pointerTopEdgePanelsSwitch.isChecked =
            settingsStore.readKey(KEY_POINTER_TOP_EDGE_PANELS, false)

        binding.pointerDragModeSwitch.isChecked =
            settingsStore.readKey(KEY_ENABLE_POINTER_DRAG_MODE, false)
        binding.selectedMouseArrowSpeedText.text = formatMouseSpeed(
            settingsStore.readKey(KEY_MOUSE_ARROW_SPEED, 1.0f).coerceIn(0.1f, 2.0f)
        )
        binding.selectedMouseWheelSpeedText.text = formatMouseSpeed(
            settingsStore.readKey(KEY_MOUSE_WHEEL_SPEED, 1.0f).coerceIn(0.1f, 3.0f)
        )
        setupWheelTuningRows()
        binding.pinPoolLocalRuleExtractionSwitch.isChecked = settingsStore.readKey(
            KEY_PIN_POOL_LOCAL_RULE_EXTRACTION,
            DEFAULT_PIN_POOL_LOCAL_RULE_EXTRACTION
        )
        val autoSaveEnabled = settingsStore.readKey(
            KEY_PIN_POOL_SAVE_SCREEN_CONTENT_IMAGES,
            true
        )
        binding.pinPoolSaveScreenContentSwitch.isChecked = autoSaveEnabled
        binding.pinPoolAutoCopyClipboardSwitch.isChecked = settingsStore.readKey(
            KEY_PIN_POOL_AUTO_COPY_IMAGE_TO_CLIPBOARD,
            DEFAULT_PIN_POOL_AUTO_COPY_IMAGE_TO_CLIPBOARD
        )

        // Translation app
        val translationApp = settingsStore.readKey(KEY_TRANSLATION_APP, "")
        updateSelectionRow(
            textView = binding.selectedTranslationAppText,
            clearButton = binding.clearTranslationAppButton,
            value = if (translationApp.isEmpty()) notSelection
            else appDisplayName(applicationContext, translationApp) ?: notSelection
        )

        // Image app
        val imageApp = settingsStore.readKey(KEY_IMAGE_APP, "")
        updateImageSelectionText(
            value = if (imageApp.isEmpty()) evoImageEditorLabel
            else appDisplayName(applicationContext, imageApp) ?: evoImageEditorLabel
        )

        // Default image sharing app
        val defaultShareImageApp = settingsStore.readKey(KEY_DEFAULT_SHARE_IMAGE_APP, "")
        updateSelectionRow(
            textView = binding.selectedDefaultShareImageAppText,
            clearButton = binding.clearDefaultShareImageAppButton,
            value = if (defaultShareImageApp.isEmpty()) notSelection
            else appDisplayName(applicationContext, defaultShareImageApp) ?: notSelection
        )

        // Search app
        val searchLink = settingsStore.readKey(KEY_SEARCH_LINK, "")
        if (searchLink.isEmpty()) {
            val searchApp = settingsStore.readKey(KEY_SEARCH_APP, "")
            updateSearchSelectionText(
                value =
                if (searchApp.isEmpty()) evoSearchLabel
                else appDisplayName(applicationContext, searchApp) ?: evoSearchLabel
            )
        } else {
            updateSearchSelectionText(searchLink)
        }
    }

    private fun setupListeners() {
        saveSwitchOnChange(binding.sideAppIndexReverseLettersSwitch, KEY_SIDE_APP_INDEX_REVERSE_LETTERS)
        binding.sideAppIndexWhitelistRow.setOnClickListener {
            showSideAppIndexWhitelistSelector()
        }
        // OCR-priority switch listener
        binding.ocrPrioritySwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                settingsStore.saveKey(KEY_OCR_PRIORITY, isChecked)
                updateOcrPriorityState(isChecked)
            }
        }

        // Double confirmation
        saveSwitchOnChange(
            binding.doubleCheckSwitch,
            KEY_INSPIRE_DOUBLE_CHECK,
            ::updateHighlightSelectionTextVisibility,
        )
        saveSwitchOnChange(binding.highlightSelectionTextSwitch, KEY_INSPIRE_HIGHLIGHT_SELECTION_TEXT)

        // Vibrate on selection enter
        saveSwitchOnChange(binding.selectionVibrateSwitch, KEY_INSPIRE_SELECTION_VIBRATE)

        saveSwitchOnChange(binding.edgeBackSwitch, KEY_INSPIRE_EDGE_BACK)

        // Delayed deletion
        saveSwitchOnChange(binding.delayRemoveImageSwitch, KEY_INSPIRE_DELAY_REMOVE_IMAGE)

        // Display search engines
        saveSwitchOnChange(binding.showEngineSwitch, KEY_INSPIRE_SHOW_ENGINE)

        saveSwitchOnChange(binding.defaultImageTextOverlaySwitch, KEY_DEFAULT_IMAGE_TEXT_OVERLAY)

        saveSwitchOnChange(binding.strongCopySwitch, KEY_INSPIRE_STRONG_COPY)

        binding.externalDropSwitch.setOnCheckedChangeListener { _, isChecked ->
            updateExternalDropSettingsEnabled()
            lifecycleScope.launch { settingsStore.saveKey(KEY_EXTERNAL_DROP_ENABLED, isChecked) }
        }
        binding.externalDropEnginesSwitch.setOnCheckedChangeListener { _, isChecked ->
            updateExternalDropSettingsEnabled()
            lifecycleScope.launch { settingsStore.saveKey(KEY_EXTERNAL_DROP_SHOW_ENGINES, isChecked) }
        }
        binding.accessibilityBlacklistRow.setOnClickListener {
            BlackListSelectAPPBottomSheet(
                this,
                lifecycleScope,
                object : SelectAPPCallBack {},
                blackListFlag = APPModel.FLAG_ACCESSIBILITY_DISABLED,
            ).show()
        }

        // Translation app selection
        binding.translationAppRow.setOnClickListener {
            openAppSelector(
                key = KEY_TRANSLATION_APP,
                textView = binding.selectedTranslationAppText,
                clearButton = binding.clearTranslationAppButton
            )
        }
        binding.clearTranslationAppButton.setOnClickListener {
            clearSingleAppSelection(
                textView = binding.selectedTranslationAppText,
                key = KEY_TRANSLATION_APP,
                clearButton = binding.clearTranslationAppButton
            )
        }

        // Image app selection
        binding.imageAppRow.setOnClickListener { showImageAppConfigDialog() }
        binding.clearImageAppButton.setOnClickListener {
            selectEvoImageEditor()
        }

        // Default image sharing app selection
        binding.defaultShareImageAppRow.setOnClickListener {
            openAppSelector(
                key = KEY_DEFAULT_SHARE_IMAGE_APP,
                textView = binding.selectedDefaultShareImageAppText,
                clearButton = binding.clearDefaultShareImageAppButton
            )
        }
        binding.clearDefaultShareImageAppButton.setOnClickListener {
            clearSingleAppSelection(
                textView = binding.selectedDefaultShareImageAppText,
                key = KEY_DEFAULT_SHARE_IMAGE_APP,
                clearButton = binding.clearDefaultShareImageAppButton
            )
        }

        binding.searchAppRow.setOnClickListener { showSearchConfigDialog() }
        binding.clearSearchAppButton.setOnClickListener {
            selectEvoSearch()
        }

        // Touchpad
        saveSwitchOnChange(binding.pointerDragModeSwitch, KEY_ENABLE_POINTER_DRAG_MODE)
        binding.mouseArrowSpeedRow.setOnClickListener {
            showMouseSpeedSheet(
                key = KEY_MOUSE_ARROW_SPEED,
                titleRes = R.string.inspire_settings_mouse_arrow_speed,
                min = 0.1f,
                max = 2.0f,
                valueView = binding.selectedMouseArrowSpeedText,
            )
        }
        binding.mouseWheelSpeedRow.setOnClickListener {
            showMouseSpeedSheet(
                key = KEY_MOUSE_WHEEL_SPEED,
                titleRes = R.string.inspire_settings_mouse_wheel_speed,
                min = 0.1f,
                max = 3.0f,
                valueView = binding.selectedMouseWheelSpeedText,
            )
        }

        saveSwitchOnChange(binding.screenContentLinkRadarSwitch, KEY_SCREEN_CONTENT_LINK_RADAR)
        saveSwitchOnChange(binding.pointerTopEdgePanelsSwitch, KEY_POINTER_TOP_EDGE_PANELS)

        saveSwitchOnChange(binding.pinPoolLocalRuleExtractionSwitch, KEY_PIN_POOL_LOCAL_RULE_EXTRACTION)

        saveSwitchOnChange(binding.pinPoolSaveScreenContentSwitch, KEY_PIN_POOL_SAVE_SCREEN_CONTENT_IMAGES)

        saveSwitchOnChange(binding.pinPoolAutoCopyClipboardSwitch, KEY_PIN_POOL_AUTO_COPY_IMAGE_TO_CLIPBOARD)
    }

    private fun saveSwitchOnChange(
        switch: CompoundButton,
        key: String,
        onChanged: ((Boolean) -> Unit)? = null,
    ) {
        switch.setOnCheckedChangeListener { _, isChecked ->
            onChanged?.invoke(isChecked)
            lifecycleScope.launch {
                settingsStore.saveKey(key, isChecked)
            }
        }
    }

    private fun updateHighlightSelectionTextVisibility(doubleCheckEnabled: Boolean) {
        binding.highlightSelectionTextRow.visibility = if (doubleCheckEnabled) View.VISIBLE else View.GONE
    }

    private fun updateOcrPriorityState(enabled: Boolean) {
        // Additional logic when OCR-priority state changes
        // Such as updating UI state or triggering related functions
    }

    private fun clearSingleAppSelection(textView: TextView, key: String, clearButton: View) {
        lifecycleScope.launch {
            updateSelectionRow(textView, clearButton, notSelection)
            settingsStore.saveKey(key, "")
            ToastHelper.showInUIThread(applicationContext, clearSelection)
        }
    }

    private fun openAppSelector(key: String, textView: TextView, clearButton: View) {
        DefaultSelectAPPBottomSheet(this, lifecycleScope, object : SelectAPPCallBack {
            override fun selectCompleted(model: APPModel) {
                updateSelectionRow(textView, clearButton, model.name)
                lifecycleScope.launch {
                    settingsStore.saveKey(key, model.pkgName)
                }
            }
        }).show()
    }

    private fun showSearchConfigDialog() {
        val options = arrayOf(
            getString(R.string.inspire_settings_use_evo_search),
            getString(R.string.inspire_settings_select_app),
            getString(R.string.inspire_settings_custom_link)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.inspire_settings_search_app_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> selectEvoSearch()
                    1 -> openSearchAppSelector()
                    2 -> showSearchLinkEditor()
                }
            }
            .show()
    }

    private fun showImageAppConfigDialog() {
        val options = arrayOf(
            getString(R.string.inspire_settings_use_evo_image_editor),
            getString(R.string.inspire_settings_select_app)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.inspire_settings_image_app_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> selectEvoImageEditor()
                    1 -> openImageAppSelector()
                }
            }
            .show()
    }

    private fun selectEvoImageEditor() {
        lifecycleScope.launch {
            updateImageSelectionText(evoImageEditorLabel)
            settingsStore.saveKey(KEY_IMAGE_APP, "")
        }
    }

    private fun openImageAppSelector() {
        DefaultSelectAPPBottomSheet(this, lifecycleScope, object : SelectAPPCallBack {
            override fun selectCompleted(model: APPModel) {
                updateImageSelectionText(model.name)
                lifecycleScope.launch {
                    settingsStore.saveKey(KEY_IMAGE_APP, model.pkgName)
                }
            }
        }).show()
    }

    private fun selectEvoSearch() {
        lifecycleScope.launch {
            updateSearchSelectionText(evoSearchLabel)
            settingsStore.saveKey(KEY_SEARCH_LINK, "")
            settingsStore.saveKey(KEY_SEARCH_APP, "")
        }
    }

    private fun openSearchAppSelector() {
        DefaultSelectAPPBottomSheet(this, lifecycleScope, object : SelectAPPCallBack {
            override fun selectCompleted(model: APPModel) {
                updateSearchSelectionText(model.name)
                lifecycleScope.launch {
                    settingsStore.saveKey(KEY_SEARCH_APP, model.pkgName)
                    settingsStore.saveKey(KEY_SEARCH_LINK, "")
                }
            }
        }).show()
    }

    private fun showSearchLinkEditor() {
        lifecycleScope.launch {
            val searchLink = settingsStore.readKey(KEY_SEARCH_LINK, "")
            showEditTextBottomSheet(
                activity = this@InspireSettingsActivity,
                coroutineScope = lifecycleScope,
                title = getString(R.string.inspire_settings_enter_link),
                hint = getString(R.string.inspire_settings_enter_link),
                defaultText = searchLink,
                onConfirm = { inputText ->
                    if (inputText.isNotEmpty()) {
                        updateSearchSelectionText(inputText)
                        lifecycleScope.launch {
                            settingsStore.saveKey(KEY_SEARCH_LINK, inputText)
                            settingsStore.saveKey(KEY_SEARCH_APP, "")
                        }
                    }
                }
            )
        }
    }

    private fun updateSelectedAppText(textView: TextView, value: String) {
        textView.text = value
    }

    private fun updateExternalDropSettingsEnabled() {
        val enabled = binding.externalDropSwitch.isChecked || binding.externalDropEnginesSwitch.isChecked
        val sidebarEnabled = enabled && (externalDropPosition == EXTERNAL_DROP_POSITION_LEFT ||
            externalDropPosition == EXTERNAL_DROP_POSITION_RIGHT)
        listOf(
            binding.externalDropSidebarMaxColumnsRow,
            binding.externalDropSidebarMaxHeightRow,
            binding.externalDropSidebarFillPriorityRow
        ).forEach { row ->
            row.isEnabled = sidebarEnabled
            row.alpha = if (sidebarEnabled) 1f else 0.5f
        }
    }

    private suspend fun setupDetailChoices() {
        val shareBehavior = settingsStore.readKey(KEY_DEFAULT_SHARE_BEHAVIOR, "tokenization")
        bindStoredChoice(
            binding.defaultShareBehaviorRow, KEY_DEFAULT_SHARE_BEHAVIOR, listOf("tokenization", "pinpool"),
            if (shareBehavior == "pinpool") "pinpool" else "tokenization",
            label = { getString(if (it == "pinpool") R.string.inspire_settings_share_to_pinpool
                else R.string.inspire_settings_share_to_tokenization) },
        )
        val positions = listOf(EXTERNAL_DROP_POSITION_BOTTOM, EXTERNAL_DROP_POSITION_LEFT, EXTERNAL_DROP_POSITION_RIGHT)
        externalDropPosition = settingsStore.readKey(KEY_EXTERNAL_DROP_POSITION, EXTERNAL_DROP_POSITION_BOTTOM)
            .takeIf { it in positions } ?: EXTERNAL_DROP_POSITION_BOTTOM
        bindStoredChoice(
            binding.externalDropPositionRow, KEY_EXTERNAL_DROP_POSITION, positions, externalDropPosition,
            label = { value ->
                getString(when (value) {
                    EXTERNAL_DROP_POSITION_LEFT -> R.string.inspire_settings_external_drop_position_left
                    EXTERNAL_DROP_POSITION_RIGHT -> R.string.inspire_settings_external_drop_position_right
                    else -> R.string.inspire_settings_external_drop_position_bottom
                })
            },
            onChanged = { value ->
                externalDropPosition = value
                updateExternalDropSettingsEnabled()
            },
        )
        bindStoredChoice(
            binding.externalDropSidebarMaxColumnsRow, KEY_EXTERNAL_DROP_SIDEBAR_MAX_COLUMNS, listOf(1, 2, 3),
            settingsStore.readKey(KEY_EXTERNAL_DROP_SIDEBAR_MAX_COLUMNS, 2).coerceIn(1, 3),
            label = { it.toString() },
        )
        bindStoredChoice(
            binding.externalDropSidebarMaxHeightRow, KEY_EXTERNAL_DROP_SIDEBAR_MAX_HEIGHT_PERCENT,
            listOf(30, 40, 50, 60, 70, 80),
            settingsStore.readKey(KEY_EXTERNAL_DROP_SIDEBAR_MAX_HEIGHT_PERCENT, 50).coerceIn(30, 80),
            label = { getString(R.string.inspire_settings_external_drop_sidebar_height_percent, it) },
        )
        val fillPriority = settingsStore.readKey(KEY_EXTERNAL_DROP_SIDEBAR_FILL_PRIORITY, EXTERNAL_DROP_FILL_HEIGHT)
        bindStoredChoice(
            binding.externalDropSidebarFillPriorityRow, KEY_EXTERNAL_DROP_SIDEBAR_FILL_PRIORITY,
            listOf(EXTERNAL_DROP_FILL_HEIGHT, EXTERNAL_DROP_FILL_COLUMNS),
            if (fillPriority == EXTERNAL_DROP_FILL_COLUMNS) EXTERNAL_DROP_FILL_COLUMNS else EXTERNAL_DROP_FILL_HEIGHT,
            label = {
                getString(if (it == EXTERNAL_DROP_FILL_COLUMNS) R.string.inspire_settings_external_drop_fill_columns
                    else R.string.inspire_settings_external_drop_fill_height)
            },
        )
        val modes = listOf(
            PIN_POOL_DISPLAY_MODE_FULLSCREEN,
            PIN_POOL_DISPLAY_MODE_LEFT_SIDEBAR,
            PIN_POOL_DISPLAY_MODE_RIGHT_SIDEBAR,
            PIN_POOL_DISPLAY_MODE_FOLLOW_TRIGGER,
        )
        val mode = settingsStore.readKey(KEY_PIN_POOL_DISPLAY_MODE, PIN_POOL_DISPLAY_MODE_RIGHT_SIDEBAR)
            .takeIf { it in modes } ?: PIN_POOL_DISPLAY_MODE_RIGHT_SIDEBAR
        bindStoredChoice(binding.pinPoolModeRow, KEY_PIN_POOL_DISPLAY_MODE, modes, mode, label = { value ->
            getString(when (value) {
                PIN_POOL_DISPLAY_MODE_FULLSCREEN -> R.string.inspire_settings_pin_pool_mode_fullscreen
                PIN_POOL_DISPLAY_MODE_LEFT_SIDEBAR -> R.string.inspire_settings_pin_pool_mode_left_sidebar
                PIN_POOL_DISPLAY_MODE_FOLLOW_TRIGGER -> R.string.inspire_settings_pin_pool_mode_follow_trigger
                else -> R.string.inspire_settings_pin_pool_mode_right_sidebar
            })
        })
    }

    private inline fun <reified T : Any> bindStoredChoice(
        row: SettingsChoiceRow,
        key: String,
        values: List<T>,
        current: T,
        label: (T) -> String,
        crossinline onChanged: (T) -> Unit = {},
    ) {
        row.setOptions(values.map(label))
        val index = values.indexOf(current)
        if (index >= 0) row.setSelection(index) else row.setStatus(label(current))
        row.setOnChoiceListener { position ->
            val value = values[position]
            lifecycleScope.launch {
                settingsStore.saveKey(key, value)
                onChanged(value)
            }
        }
    }

    private fun updateSelectionRow(textView: TextView, clearButton: View, value: String) {
        updateSelectedAppText(textView, value)
        clearButton.visibility = if (value == notSelection) View.GONE else View.VISIBLE
    }

    private fun updateSearchSelectionText(value: String) {
        updateSelectedAppText(binding.selectedSearchAppText, value)
        binding.clearSearchAppButton.visibility = if (
            value == evoSearchLabel
        ) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    private fun updateImageSelectionText(value: String) {
        updateSelectedAppText(binding.selectedImageAppText, value)
        binding.clearImageAppButton.visibility = if (
            value == evoImageEditorLabel
        ) {
            View.GONE
        } else {
            View.VISIBLE
        }
    }

    private fun showMouseSpeedSheet(
        key: String,
        titleRes: Int,
        min: Float,
        max: Float,
        valueView: TextView,
    ) {
        lifecycleScope.launch {
            val current = settingsStore.readKey(key, 1.0f).coerceIn(min, max)
            SettingsSliderBottomSheet(
                activity = this@InspireSettingsActivity,
                titleRes = titleRes,
                initialValue = current,
                valueFrom = min,
                valueTo = max,
                stepSize = 0.1f,
                formatValue = ::formatMouseSpeed,
            ) { value ->
                lifecycleScope.launch {
                    settingsStore.saveKey(key, value)
                    valueView.text = formatMouseSpeed(value)
                }
            }.show()
        }
    }

    private fun formatMouseSpeed(speed: Float): String = "%.1fx".format(speed)

    private suspend fun setupWheelTuningRows() {
        listOf(
            WheelTuningRow(
                key = KEY_MOUSE_WHEEL_DEAD_ZONE_PERCENT,
                titleRes = R.string.inspire_settings_mouse_wheel_dead_zone,
                formatRes = R.string.display_percent,
                min = MouseWheelTuning.DEAD_ZONE_MIN,
                max = MouseWheelTuning.DEAD_ZONE_MAX,
                default = MouseWheelTuning.DEAD_ZONE_DEFAULT,
                step = MouseWheelTuning.DEAD_ZONE_STEP,
                row = binding.mouseWheelDeadZoneRow,
                valueView = binding.selectedMouseWheelDeadZoneText,
            ),
            WheelTuningRow(
                key = KEY_MOUSE_WHEEL_STEP_DISTANCE_DP,
                titleRes = R.string.inspire_settings_mouse_wheel_step_distance,
                formatRes = R.string.inspire_settings_pointer_touch_area_offset_dp,
                min = MouseWheelTuning.STEP_DISTANCE_MIN,
                max = MouseWheelTuning.STEP_DISTANCE_MAX,
                default = MouseWheelTuning.STEP_DISTANCE_DEFAULT,
                step = MouseWheelTuning.STEP_DISTANCE_STEP,
                row = binding.mouseWheelStepDistanceRow,
                valueView = binding.selectedMouseWheelStepDistanceText,
            ),
            WheelTuningRow(
                key = KEY_MOUSE_WHEEL_SWIPE_DURATION_MS,
                titleRes = R.string.inspire_settings_mouse_wheel_swipe_duration,
                formatRes = R.string.action_delay_milliseconds,
                min = MouseWheelTuning.SWIPE_DURATION_MIN,
                max = MouseWheelTuning.SWIPE_DURATION_MAX,
                default = MouseWheelTuning.SWIPE_DURATION_DEFAULT,
                step = MouseWheelTuning.SWIPE_DURATION_STEP,
                row = binding.mouseWheelSwipeDurationRow,
                valueView = binding.selectedMouseWheelSwipeDurationText,
            ),
        ).forEach { spec ->
            bindWheelTuningRow(spec)
        }
    }

    private suspend fun bindWheelTuningRow(spec: WheelTuningRow) {
        val initial = settingsStore.readKey(spec.key, spec.default)
            .coerceIn(spec.min, spec.max)
        updateWheelTuningValue(spec, initial)
        spec.row.setOnClickListener { showWheelTuningSheet(spec) }
    }

    private fun updateWheelTuningValue(spec: WheelTuningRow, value: Int) {
        val resolved = value.coerceIn(spec.min, spec.max)
        spec.valueView.text = getString(spec.formatRes, resolved)
    }

    private fun showWheelTuningSheet(spec: WheelTuningRow) {
        lifecycleScope.launch {
            val current = settingsStore.readKey(spec.key, spec.default)
                .coerceIn(spec.min, spec.max)
            SettingsSliderBottomSheet(
                activity = this@InspireSettingsActivity,
                titleRes = spec.titleRes,
                initialValue = current.toFloat(),
                valueFrom = spec.min.toFloat(),
                valueTo = spec.max.toFloat(),
                stepSize = spec.step,
                formatValue = { value -> getString(spec.formatRes, value.toInt()) },
            ) { value ->
                lifecycleScope.launch {
                    val tuning = value.toInt().coerceIn(spec.min, spec.max)
                    settingsStore.saveKey(spec.key, tuning)
                    updateWheelTuningValue(spec, tuning)
                }
            }.show()
        }
    }

}
