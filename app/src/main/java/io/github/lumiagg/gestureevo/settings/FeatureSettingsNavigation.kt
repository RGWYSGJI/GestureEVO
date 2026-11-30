package io.github.lumiagg.gestureevo.settings

import android.content.Intent
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isGone
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.ActivityInspireSettingsBinding
import io.github.lumiagg.gestureevo.settings.ui.SettingsSectionCard

private const val EXTRA_FEATURE_PAGE = "extra_feature_page"

/**
 * Shows the feature directory or one of the larger feature pages in place.
 *
 * The directory keeps small settings cards on one screen; the four large modules
 * get a dedicated page so the initial screen stays scannable.
 */
internal class FeatureSettingsNavigation(
    private val activity: InspireSettingsActivity,
    private val binding: ActivityInspireSettingsBinding,
) {
    private data class Page(
        val card: View,
        val entry: View,
        val titleRes: Int,
    )

    private val pages = listOf(
        Page(binding.screenContentSwitchCard, binding.screenContentEntry, R.string.inspire_settings_screen_content_title),
        Page(binding.pointerFeatureCard, binding.pointerEntry, R.string.inspire_settings_pointer_settings_title),
        Page(binding.defaultShareBehaviorCard, binding.shareEntry, R.string.inspire_settings_share_settings_title),
        Page(binding.globalPressCard, binding.globalPressEntry, R.string.global_press_settings_title),
    )
    private val directoryExtras = listOf(
        binding.appSelectionCard,
        binding.sideAppIndexSettingsCard,
        binding.pinPoolCard,
        binding.accessibilitySettingsCard,
    )
    private var currentPage: Page? = null

    fun install(intent: Intent) {
        pages.forEach { page ->
            page.entry.setOnClickListener { showPage(page) }
        }
        binding.linkDistributionEntry.setOnClickListener {
            activity.startActivity(Intent(activity, LinkRuleSettingsActivity::class.java))
        }
        binding.externalActionEntry.setOnClickListener {
            activity.startActivity(Intent(activity, ExternalActionSettingsActivity::class.java))
        }
        activity.onBackPressedDispatcher.addCallback(activity, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentPage != null) {
                    showDirectory()
                } else {
                    isEnabled = false
                    activity.onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        val requested = intent.getIntExtra(EXTRA_FEATURE_PAGE, View.NO_ID)
        val anchor = intent.getIntExtra(SettingsSearchNavigator.EXTRA_TARGET_VIEW_ID, View.NO_ID)
        val page = pages.firstOrNull { it.card.id == requested }
            ?: pageForAnchor(anchor)
        if (page != null) {
            showPage(page)
        } else {
            showDirectory()
        }
    }

    private fun pageForAnchor(anchor: Int): Page? {
        if (anchor == View.NO_ID) return null
        val target = binding.root.findViewById<View>(anchor) ?: return null
        return generateSequence<View>(target) { it.parent as? View }
            .firstNotNullOfOrNull { view -> pages.firstOrNull { it.card.id == view.id } }
    }

    private fun showDirectory() {
        currentPage = null
        activity.intent.removeExtra(EXTRA_FEATURE_PAGE)
        binding.featureDirectory.isGone = false
        (binding.featureDirectory as SettingsSectionCard).setExpanded(true)
        directoryExtras.forEach { it.isGone = false }
        pages.forEach { it.card.isGone = true }
        binding.toolbar.title = activity.getString(R.string.inspire_settings_title)
    }

    private fun showPage(page: Page) {
        currentPage = page
        activity.intent.putExtra(EXTRA_FEATURE_PAGE, page.card.id)
        binding.featureDirectory.isGone = true
        directoryExtras.forEach { it.isGone = true }
        pages.forEach { it.card.isGone = it != page }
        page.card.isGone = false
        (page.card as SettingsSectionCard).setExpanded(true)
        binding.toolbar.title = activity.getString(page.titleRes)
    }
}
