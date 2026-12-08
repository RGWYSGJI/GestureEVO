package io.github.lumiagg.gestureevo.settings

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.github.lumiagg.gestureevo.databinding.ActivitySleepSettingsBinding
import io.github.lumiagg.gestureevo.sleep.SleepPinRecorder
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.saveKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import kotlinx.coroutines.launch

class SleepSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySleepSettingsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivitySleepSettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setupToolbar()
        setupSwitch()
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        binding.toolbar.setNavigationOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun setupSwitch() {
        lifecycleScope.launch {
            binding.sleepTrackingSwitch.isChecked =
                settingsStore.readKey(SleepPinRecorder.KEY_ENABLED, true)
        }
        binding.sleepTrackingSwitch.setOnCheckedChangeListener { _, checked ->
            lifecycleScope.launch {
                settingsStore.saveKey(SleepPinRecorder.KEY_ENABLED, checked)
            }
        }
    }
}
