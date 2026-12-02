package io.github.lumiagg.gestureevo.settings

import io.github.lumiagg.gestureevo.utils.ioResult
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import androidx.activity.OnBackPressedCallback
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.ActivityLinkRuleSettingsBinding
import io.github.lumiagg.gestureevo.link.LinkConfigTransfer
import io.github.lumiagg.gestureevo.link.LinkDispatchRule
import io.github.lumiagg.gestureevo.link.LinkRuleRepository
import io.github.lumiagg.gestureevo.link.LinkLauncher
import io.github.lumiagg.gestureevo.utils.dp2px
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import io.github.lumiagg.gestureevo.utils.VibratorUtils
import io.github.lumiagg.gestureevo.settings.ui.LinkRuleAdapter
import io.github.lumiagg.gestureevo.settings.ui.LinkExemptsBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.LinkExtractsBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.LinkTemplateImportBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.LinkRuleEditBottomSheet
import io.github.lumiagg.gestureevo.settings.ui.bindLinkRadarSwitch
import io.github.lumiagg.gestureevo.utils.app.appDisplayNameFromDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.lumiagg.gestureevo.utils.ToastHelper

/**
 * Full settings screen for link routing.
 *
 * Rules are listed in match order: the list is the priority, and dragging a row rewrites the
 * stored priority so the new order survives a restart. A search field filters by name, pattern
 * or target app without changing the underlying order.
 */
class LinkRuleSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLinkRuleSettingsBinding
    private lateinit var adapter: LinkRuleAdapter
    private lateinit var touchHelper: ItemTouchHelper
    private val selectionBackCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = finishSelection()
    }
    private val allRules = mutableListOf<LinkDispatchRule>()
    private var filteredRules = listOf<LinkDispatchRule>()
    private var searchQuery = ""
    private val appNameCache = mutableMapOf<String, String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLinkRuleSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener {
            if (adapter.selectionMode) finishSelection() else finish()
        }
        onBackPressedDispatcher.addCallback(this, selectionBackCallback)

        setupRulesList()
        setupEntries()
        setupRadarSwitch()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    /** 链接雷达开关：雷达运行时读取同一 key。 */
    private fun setupRadarSwitch() {
        bindLinkRadarSwitch(binding.radarSwitch)
        lifecycleScope.launch {
            binding.smallWindowSwitch.isChecked = settingsStore.readKey(
                LinkLauncher.KEY_LINK_OPEN_IN_SMALL_WINDOW, false
            )
        }
        binding.smallWindowSwitch.setOnCheckedChangeListener { _, isChecked ->
            lifecycleScope.launch {
                settingsStore.saveKey(LinkLauncher.KEY_LINK_OPEN_IN_SMALL_WINDOW, isChecked)
            }
        }
    }

    private fun setupRulesList() {
        adapter = LinkRuleAdapter(
            iconScope = lifecycleScope,
            onClick = { rule ->
                if (adapter.selectionMode) adapter.toggleSelection(rule.id) else openEditor(rule)
            },
            onToggle = { rule, enabled -> persistRule(rule.copy(isEnabled = enabled)) },
            onEnterSelection = { rule -> startSelectionWith(rule) },
            onToggleSelection = { rule -> adapter.toggleSelection(rule.id) },
            onStartDrag = { holder ->
                if (searchQuery.isBlank() && !adapter.selectionMode) touchHelper.startDrag(holder)
            }
        )
        adapter.onSelectionCountChanged = { count ->
            binding.selectionToolbar.visibility = if (adapter.selectionMode) View.VISIBLE else View.GONE
            binding.linkScrollView.setPadding(0, 0, 0, if (adapter.selectionMode) 96f.dp2px.toInt() else 0)
            binding.selectionCount.text = getString(R.string.link_selection_title, count)
            binding.deleteSelected.isEnabled = count > 0
            selectionBackCallback.isEnabled = adapter.selectionMode
        }
        binding.rulesRecyclerView.layoutManager = LinearLayoutManager(this)
        binding.rulesRecyclerView.adapter = adapter
        (binding.rulesRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false

        // Dragging is only meaningful on the unfiltered, non-selecting list, otherwise the new
        // order would be ambiguous.
        touchHelper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0
        ) {
            override fun isLongPressDragEnabled(): Boolean = false

            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int =
                if (searchQuery.isBlank() && !adapter.selectionMode) {
                    makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
                } else 0

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
                adapter.move(from, to)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                persistOrder()
            }
        })
        touchHelper.attachToRecyclerView(binding.rulesRecyclerView)
        binding.closeSelection.setOnClickListener { finishSelection() }
        binding.selectAll.setOnClickListener { adapter.selectAll() }
        binding.deleteSelected.setOnClickListener { confirmBatchDelete(adapter.selectedRules()) }

        binding.searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                searchQuery = s?.toString().orEmpty()
                // Filtering while selecting would hide rows the user marked for deletion.
                if (adapter.selectionMode) finishSelection()
                applyFilter()
            }
        })
    }

    /** Keep multi-selection inside the rule section so the screen layout stays stable. */
    private fun startSelectionWith(firstRule: LinkDispatchRule) {
        VibratorUtils.vibrator(this, false)
        binding.searchInput.clearFocus()
        androidx.core.view.WindowCompat.getInsetsController(window, binding.root)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        adapter.enterSelection(firstRule.id)
    }

    private fun finishSelection() {
        adapter.clearSelection()
    }

    private fun confirmBatchDelete(rules: List<LinkDispatchRule>) {
        if (rules.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.link_rule_delete)
            .setMessage(getString(R.string.link_selection_delete_confirm, rules.size))
            .setPositiveButton(R.string.link_rule_delete) { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        val ids = rules.map { it.id }.toSet()
                        LinkRuleRepository.updateRules(this@LinkRuleSettingsActivity) { current ->
                            current.filterNot { it.id in ids }
                        }
                    }
                    finishSelection()
                    reload()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun setupEntries() {
        binding.addRuleRow.setOnClickListener { openEditor(null) }
        binding.templatesRow.setOnClickListener {
            LinkTemplateImportBottomSheet(this, lifecycleScope) { reload() }.show()
        }
        binding.exemptsRow.setOnClickListener {
            LinkExemptsBottomSheet(this, lifecycleScope).show()
        }
        binding.extractsRow.setOnClickListener {
            LinkExtractsBottomSheet(this, lifecycleScope).show()
        }
        binding.exportRow.setOnClickListener { exportConfig() }
        binding.importRow.setOnClickListener { importConfig() }
    }

    private fun reload() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                LinkRuleRepository.loadRules(this@LinkRuleSettingsActivity)
            }
            allRules.clear()
            allRules.addAll(loaded)
            appNameCache.clear()
            loaded.map { it.targetPackage }.filter { it.isNotEmpty() }.distinct().forEach { pkg ->
                val name = ioResult { appDisplayNameFromDatabase(this@LinkRuleSettingsActivity, pkg) }.getOrNull().orEmpty()
                if (name.isNotEmpty()) appNameCache[pkg] = name
            }
            applyFilter()
        }
    }

    private fun applyFilter() {
        filteredRules = if (searchQuery.isBlank()) {
            allRules.toList()
        } else {
            val query = searchQuery.trim()
            allRules.filter { rule ->
                rule.name.contains(query, ignoreCase = true) ||
                    rule.pattern.contains(query, ignoreCase = true) ||
                    appNameCache[rule.targetPackage]?.contains(query, ignoreCase = true) == true ||
                    rule.targetPackage.contains(query, ignoreCase = true)
            }
        }
        adapter.submit(filteredRules, appNameCache, searchQuery.isBlank())
        binding.rulesSummary.text = if (searchQuery.isBlank()) {
            getString(R.string.link_rules_summary, allRules.size, allRules.count { it.isEnabled })
        } else {
            getString(R.string.link_rules_filtered_summary, filteredRules.size, allRules.size)
        }
        binding.rulesEmptyView.setText(
            if (searchQuery.isBlank()) R.string.link_rule_empty_help else R.string.link_rules_no_results
        )
        binding.rulesEmptyView.visibility =
            if (filteredRules.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun openEditor(rule: LinkDispatchRule?) {
        LinkRuleEditBottomSheet(
            activity = this,
            coroutineScope = lifecycleScope,
            original = rule,
            onSaved = { reload() }
        ).show()
    }


    private fun persistRule(rule: LinkDispatchRule) {
        // Update the row in place: a full reload re-binds every row and cancels the switch
        // animation, which read as lag.
        replaceInLists(rule)
        if (searchQuery.isBlank()) {
            binding.rulesSummary.text = getString(
                R.string.link_rules_summary, allRules.size, allRules.count { it.isEnabled }
            )
        }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                LinkRuleRepository.updateRules(this@LinkRuleSettingsActivity) { current ->
                    current.map { if (it.id == rule.id) it.copy(isEnabled = rule.isEnabled) else it }
                }
            }
        }
    }

    /** Replaces one rule in the master list and the visible adapter rows. */
    private fun replaceInLists(rule: LinkDispatchRule) {
        val index = allRules.indexOfFirst { it.id == rule.id }
        if (index >= 0) allRules[index] = rule
        val visibleIndex = filteredRules.indexOfFirst { it.id == rule.id }
        if (visibleIndex >= 0) {
            filteredRules = filteredRules.toMutableList().also { it[visibleIndex] = rule }
            adapter.updateItem(rule)
        }
    }

    /** Rewrites priority from the current visual order so a drag survives a restart. */
    private fun persistOrder() {
        if (searchQuery.isNotBlank()) return
        val order = adapter.currentRules().map { it.id }
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                LinkRuleRepository.updateRules(this@LinkRuleSettingsActivity) { current ->
                    val indexed = current.associateBy { it.id }
                    (order.mapNotNull(indexed::get) + current.filterNot { it.id in order })
                        .mapIndexed { index, rule -> rule.copy(priority = index) }
                }
            }
            reload()
        }
    }

    private fun exportConfig() {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { LinkConfigTransfer.exportToClipboard(this@LinkRuleSettingsActivity) }
            ToastHelper.showInUIThread(this@LinkRuleSettingsActivity, R.string.link_rule_export_done)
        }
    }

    private fun importConfig() {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                LinkConfigTransfer.importFromClipboard(this@LinkRuleSettingsActivity)
            }
            val message = when {
                result.error == "clipboard_empty" -> getString(R.string.link_rule_import_empty)
                !result.isSuccess -> getString(R.string.link_rule_import_invalid)
                else -> getString(
                    R.string.link_rule_import_result,
                    result.rulesAdded,
                    result.exemptsAdded
                )
            }
            ToastHelper.showInUIThread(this@LinkRuleSettingsActivity, message)
            reload()
        }
    }
}
