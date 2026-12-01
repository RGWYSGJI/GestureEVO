package io.github.lumiagg.gestureevo.settings

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.databinding.ActivitySettingsBinding
import io.github.lumiagg.gestureevo.gesture.config.ActionConfig
import io.github.lumiagg.gestureevo.gesture.config.FreeTriggerDataManager
import io.github.lumiagg.gestureevo.gesture.config.GestureActionDataManager
import io.github.lumiagg.gestureevo.settings.ui.showAboutBottomSheet
import io.github.lumiagg.gestureevo.utils.DynamicColorUtils
import io.github.lumiagg.gestureevo.utils.PreferenceDataStoreAdapter
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {
    lateinit var binding: ActivitySettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupSystemBars()
        applySystemBarInsets()

        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.settings, SettingsFragment())
                .commit()
        }
    }

    private fun setupSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = DynamicColorUtils.surfaceContainerColor
    }

    private fun applySystemBarInsets() {
        val initialTop = binding.appBar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.appBar) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                view.paddingLeft,
                initialTop + systemBars.top,
                view.paddingRight,
                view.paddingBottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.appBar)
    }

    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            setDivider(null)
            listView.clipToPadding = false
            val initialBottom = listView.paddingBottom
            ViewCompat.setOnApplyWindowInsetsListener(listView) { list, insets ->
                val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                list.setPadding(list.paddingLeft, list.paddingTop, list.paddingRight,
                    initialBottom + bottom + (16 * resources.displayMetrics.density).toInt())
                insets
            }
            ViewCompat.requestApplyInsets(listView)
        }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            preferenceManager.preferenceDataStore =
                PreferenceDataStoreAdapter(requireContext().settingsStore, lifecycleScope)
            setPreferencesFromResource(R.xml.root_preferences, rootKey)
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    refreshConfigurationSummaries()
                }
            }

            bindPreference("preferenceConfigTrigger", FreeTriggerSettingsActivity::class.java)
            bindPreference("preferenceActionView", ActionViewSettingsActivity::class.java)
            bindPreference("preferenceSearch", SearchEngineSettingsActivity::class.java)
            bindPreference("preferenceInspire", InspireSettingsActivity::class.java)
            bindPreference("preferenceAppearance", AppearanceSettingsActivity::class.java)
            bindPreference("preferenceData", DataBackActivity::class.java)
            bindPreference("preferenceBackgroundStability", BackgroundStabilityActivity::class.java)
            bindPreference("preferenceAbout") {
                showAboutBottomSheet(requireActivity() as AppCompatActivity)
            }
        }

        private fun bindPreference(key: String, action: () -> Unit) {
            findPreference<Preference>(key)?.setOnPreferenceClickListener {
                action()
                true
            }
        }

        private fun bindPreference(key: String, target: Class<*>) {
            bindPreference(key) {
                startActivity(Intent(requireContext(), target))
            }
        }

        private suspend fun refreshConfigurationSummaries() {
            val context = requireContext().applicationContext
            try {
                val triggers = FreeTriggerDataManager.readTriggers(context)
                val groups = GestureActionDataManager.readActionListTags(context)
                findPreference<Preference>("preferenceConfigTrigger")?.summary = getString(
                    R.string.settings_trigger_count, triggers.size, triggers.count { it.enable }
                )
                findPreference<Preference>("preferenceActionView")?.summary = getString(
                    R.string.settings_wheel_count, groups.size,
                    groups.firstOrNull { it.tag == ActionConfig.DEFAULT_TAG }?.name.orEmpty()
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("SettingsActivity", "Unable to read configuration summaries", failure)
                listOf("preferenceConfigTrigger", "preferenceActionView").forEach {
                    findPreference<Preference>(it)?.setSummary(R.string.settings_summary_unavailable)
                }
            }
        }
    }
}
