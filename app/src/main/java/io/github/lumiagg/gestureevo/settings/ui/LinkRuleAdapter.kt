package io.github.lumiagg.gestureevo.settings.ui

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.ItemLinkRuleBinding
import io.github.lumiagg.gestureevo.link.LinkDispatchRule
import io.github.lumiagg.gestureevo.link.LinkMatchType
import io.github.lumiagg.gestureevo.utils.icon.bindAppIcon
import kotlinx.coroutines.CoroutineScope

/**
 * Adapter for the link rule list.
 *
 * The list is the priority order, so [move] only changes row positions and leaves the actual
 * priority rewrite to the screen. Toggling a rule uses [updateItem] (a plain item change) so the
 * switch keeps its animation; a full [submit] is reserved for reloads and filtering.
 *
 * Long press enters selection mode: rows toggle on tap, [selectAll] marks everything and
 * [selectedRules] hands the batch to the caller for deletion.
 */
internal class LinkRuleAdapter(
    private val iconScope: CoroutineScope,
    private val onClick: (LinkDispatchRule) -> Unit,
    private val onToggle: (LinkDispatchRule, Boolean) -> Unit,
    private val onEnterSelection: (LinkDispatchRule) -> Unit,
    private val onToggleSelection: (LinkDispatchRule) -> Unit,
    private val onStartDrag: (RecyclerView.ViewHolder) -> Unit
) : RecyclerView.Adapter<LinkRuleAdapter.Holder>() {

    private val items = mutableListOf<LinkDispatchRule>()
    private var names: Map<String, String> = emptyMap()
    private var canReorder = true

    var selectionMode = false
        private set
    private val selectedIds = mutableSetOf<String>()
    var onSelectionCountChanged: (Int) -> Unit = {}

    val selectionCount: Int get() = selectedIds.size

    fun enterSelection(firstId: String) {
        selectionMode = true
        selectedIds.clear()
        selectedIds.add(firstId)
        notifyItemRangeChanged(0, itemCount, SelectionChanged)
        onSelectionCountChanged(selectionCount)
    }

    fun toggleSelection(id: String) {
        if (selectedIds.contains(id)) selectedIds.remove(id) else selectedIds.add(id)
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0) notifyItemChanged(index, SelectionChanged)
        onSelectionCountChanged(selectionCount)
    }

    fun selectAll() {
        selectedIds.clear()
        selectedIds.addAll(items.map { it.id })
        notifyItemRangeChanged(0, itemCount, SelectionChanged)
        onSelectionCountChanged(selectionCount)
    }

    fun clearSelection() {
        if (!selectionMode && selectedIds.isEmpty()) return
        selectionMode = false
        selectedIds.clear()
        notifyItemRangeChanged(0, itemCount, SelectionChanged)
        onSelectionCountChanged(0)
    }

    fun selectedRules(): List<LinkDispatchRule> = items.filter { it.id in selectedIds }

    fun submit(rules: List<LinkDispatchRule>, appNames: Map<String, String>, canReorder: Boolean) {
        this.canReorder = canReorder
        selectedIds.retainAll(rules.map { it.id }.toSet())
        items.clear()
        items.addAll(rules)
        names = appNames.toMap()
        notifyDataSetChanged()
        onSelectionCountChanged(selectionCount)
    }

    fun currentRules(): List<LinkDispatchRule> = items.toList()

    /** In-place update for a toggle: no full rebind, so the switch animation is smooth. */
    fun updateItem(rule: LinkDispatchRule) {
        val index = items.indexOfFirst { it.id == rule.id }
        if (index >= 0) {
            items[index] = rule
            notifyItemChanged(index)
        }
    }

    fun move(from: Int, to: Int) {
        if (from !in items.indices || to !in items.indices) return
        val moved = items.removeAt(from)
        items.add(to, moved)
        notifyItemMoved(from, to)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val rowBinding = ItemLinkRuleBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return Holder(rowBinding)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(
            items[position],
            names,
            iconScope,
            selectionMode,
            items[position].id in selectedIds,
            onClick,
            onToggle,
            onEnterSelection,
            onToggleSelection,
            canReorder,
            onStartDrag
        )
    }

    private object SelectionChanged

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.all { it === SelectionChanged }) {
            holder.bindSelection(items[position], selectionMode, items[position].id in selectedIds,
                canReorder, onClick, onEnterSelection, onToggleSelection)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    override fun getItemCount(): Int = items.size

    class Holder(private val rowBinding: ItemLinkRuleBinding) :
        RecyclerView.ViewHolder(rowBinding.root) {

        @SuppressLint("ClickableViewAccessibility")
        fun bind(
            rule: LinkDispatchRule,
            appNames: Map<String, String>,
            iconScope: CoroutineScope,
            selectionMode: Boolean,
            selected: Boolean,
            onClick: (LinkDispatchRule) -> Unit,
            onToggle: (LinkDispatchRule, Boolean) -> Unit,
            onEnterSelection: (LinkDispatchRule) -> Unit,
            onToggleSelection: (LinkDispatchRule) -> Unit,
            canReorder: Boolean,
            onStartDrag: (RecyclerView.ViewHolder) -> Unit
        ) {
            val context = rowBinding.root.context
            rowBinding.ruleName.text = rule.name.ifBlank { rule.pattern }

            val appLabel = if (rule.targetPackage.isBlank()) {
                context.getString(R.string.link_rule_redispatch_target)
            } else appNames[rule.targetPackage] ?: rule.targetPackage
            rowBinding.ruleTarget.text = appLabel
            rowBinding.rulePattern.text = rule.pattern
            bindRuleStatus(rule)
            rowBinding.appIcon.bindAppIcon(
                iconScope,
                rule.targetPackage,
                rule.iconPath.orEmpty(),
                placeholderInset = 0,
            )

            rowBinding.enabledSwitch.contentDescription = context.getString(R.string.link_rule_enable_named, rule.name.ifBlank { rule.pattern })
            bindSelection(rule, selectionMode, selected, canReorder, onClick, onEnterSelection, onToggleSelection)
            rowBinding.dragHandle.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN && canReorder && !selectionMode) {
                    onStartDrag(this)
                }
                false
            }

            // Rows opt out of the system long-press haptic: entering selection vibrates
            // exactly once from startSelectionWith() instead of a system buzz plus a
            // drag-start buzz.
            rowBinding.root.isHapticFeedbackEnabled = false
            rowBinding.enabledSwitch.setOnCheckedChangeListener(null)
            rowBinding.enabledSwitch.isChecked = rule.isEnabled
            rowBinding.enabledSwitch.setOnCheckedChangeListener { _, checked ->
                onToggle(rule, checked)
            }
        }

        private fun bindRuleStatus(rule: LinkDispatchRule) {
            val context = rowBinding.root.context
            val hitLabel = if (rule.hitCount > 0) {
                context.getString(R.string.link_rule_hit_stats, rule.hitCount)
            } else {
                context.getString(R.string.link_rule_never_hit)
            }
            val matchLabel = context.getString(when (rule.matchType) {
                LinkMatchType.CONTAINS -> R.string.link_rule_match_contains_short
                LinkMatchType.REGEX -> R.string.link_rule_match_regex_short
                LinkMatchType.EXACT -> R.string.link_rule_match_exact_short
            })
            val status = if (rule.isEnabled) hitLabel else context.getString(R.string.link_rule_disabled)
            rowBinding.ruleDetail.text = "$matchLabel · $status"
            rowBinding.ruleIdentity.alpha = if (rule.isEnabled) 1f else 0.65f
            rowBinding.rulePattern.alpha = if (rule.isEnabled) 1f else 0.65f
        }

        fun bindSelection(
            rule: LinkDispatchRule,
            selectionMode: Boolean,
            selected: Boolean,
            canReorder: Boolean,
            onClick: (LinkDispatchRule) -> Unit,
            onEnterSelection: (LinkDispatchRule) -> Unit,
            onToggleSelection: (LinkDispatchRule) -> Unit
        ) {
            val context = rowBinding.root.context
            // A fixed trailing slot prevents text reflow when switching to multi-selection.
            rowBinding.enabledSwitch.visibility = if (selectionMode) View.GONE else View.VISIBLE
            rowBinding.selectionCheck.visibility = if (selectionMode) View.VISIBLE else View.GONE
            rowBinding.selectionCheck.isChecked = selected
            rowBinding.root.isActivated = selected
            ViewCompat.setStateDescription(rowBinding.root, if (selectionMode) {
                context.getString(if (selected) R.string.link_rule_selected else R.string.link_rule_not_selected)
            } else null)
            rowBinding.dragHandle.visibility = if (selectionMode || !canReorder) View.INVISIBLE else View.VISIBLE
            if (selectionMode) {
                rowBinding.root.setOnClickListener { onToggleSelection(rule) }
                rowBinding.root.setOnLongClickListener(null)
            } else {
                rowBinding.root.setOnClickListener { onClick(rule) }
                // Long press enters selection mode; there is no per-row delete button.
                rowBinding.root.setOnLongClickListener {
                    onEnterSelection(rule)
                    true
                }
            }
        }
    }
}
