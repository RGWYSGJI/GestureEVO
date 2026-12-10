package io.github.lumiagg.gestureevo.pin

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.utils.NotificationPermissionUtils
import io.github.lumiagg.gestureevo.utils.ToastHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Transparent host for the same Material date/time pickers used by the Pin pool.
 * On confirmation the floating content is added to the Pin pool (or moved into
 * the general category when it already exists) and the reminder is attached
 * to that row, so the scheduled item stays visible, cancelable and marked.
 */
class FloatingReminderActivity : AppCompatActivity() {
    private var reminderScheduled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!NotificationPermissionUtils.canPostNotifications(this)) {
            NotificationPermissionUtils.showDisabledPromptIfNeeded(this)
            finish()
            return
        }
        if (savedInstanceState == null) showDatePicker()
    }

    private fun showDatePicker() {
        val picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(R.string.pin_pool_reminder_pick_date)
            .setSelection(MaterialDatePicker.todayInUtcMilliseconds())
            .build()
        picker.addOnPositiveButtonClickListener { selectedDate ->
            showTimePicker(selectedDate)
        }
        // Back/outside touch fires OnCancelListener; the cancel button only notifies negative listeners.
        picker.addOnCancelListener { finish() }
        picker.addOnNegativeButtonClickListener { finish() }
        picker.show(supportFragmentManager, "floating_reminder_date")
    }

    private fun showTimePicker(selectedDate: Long) {
        val initialTime = Calendar.getInstance()
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setInputMode(MaterialTimePicker.INPUT_MODE_CLOCK)
            .setHour(initialTime.get(Calendar.HOUR_OF_DAY))
            .setMinute(initialTime.get(Calendar.MINUTE))
            .setTitleText(R.string.pin_pool_reminder_pick_time)
            .build()
        var reshow = false
        picker.addOnPositiveButtonClickListener {
            val triggerAt = buildReminderTime(selectedDate, picker.hour, picker.minute)
            if (triggerAt <= System.currentTimeMillis()) {
                ToastHelper.showInUIThread(this, getString(R.string.pin_pool_reminder_time_invalid))
                reshow = true
                return@addOnPositiveButtonClickListener
            }
            scheduleAsPinItem(triggerAt)
        }
        picker.addOnDismissListener {
            if (reshow && !isFinishing) {
                window.decorView.post { showTimePicker(selectedDate) }
            }
        }
        picker.addOnCancelListener { finish() }
        picker.addOnNegativeButtonClickListener { finish() }
        picker.show(supportFragmentManager, "floating_reminder_time")
    }

    /**
     * Adds the floating content to the pin pool and schedules the reminder on that row.
     * Falls back to the notification-only reminder when the content cannot be stored.
     */
    private fun scheduleAsPinItem(triggerAt: Long) {
        val text = intent.getStringExtra(EXTRA_TEXT)?.trim()
        val imagePath = intent.getStringExtra(EXTRA_IMAGE_PATH)
        val appContext = applicationContext
        lifecycleScope.launch {
            try {
                val item = withContext(Dispatchers.IO) {
                    when {
                        !text.isNullOrEmpty() -> findOrMoveTextPin(appContext, text)
                        imagePath != null -> findOrMoveImagePin(appContext, imagePath)
                        else -> null
                    }
                }
                if (item != null) {
                    PinPoolStore.updateReminderAt(appContext, item, triggerAt)
                    PinPoolReminderManager.schedule(appContext, item, triggerAt)
                    imagePath?.let { path -> runCatching { File(path).delete() } }
                } else {
                    PinPoolReminderManager.scheduleFloating(appContext, text, imagePath, triggerAt)
                }
                reminderScheduled = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to store the floating reminder in the pin pool", e)
                runCatching {
                    PinPoolReminderManager.scheduleFloating(appContext, text, imagePath, triggerAt)
                }.also { reminderScheduled = it.isSuccess }
            } finally {
                if (!isFinishing && !isDestroyed) {
                    ToastHelper.showInUIThread(
                        this@FloatingReminderActivity,
                        getString(R.string.pin_pool_reminder_scheduled, formatReminderTime(triggerAt))
                    )
                    finish()
                }
            }
        }
    }

    private suspend fun findOrMoveTextPin(context: Context, text: String): PinPoolItem? {
        val candidates = PinPoolStore.loadPins(context)
            .filter { it.type == PinType.TEXT && it.text == text }
        val existing = candidates.firstOrNull { it.resolvedCategory() == PinPoolCategory.GENERAL }
            ?: candidates.firstOrNull()
            ?: return PinPoolStore.addTextPin(context, text, PinPoolCategory.GENERAL)
        if (existing.resolvedCategory() != PinPoolCategory.GENERAL) {
            PinPoolStore.updateCategory(context, existing, PinPoolCategory.GENERAL)
        }
        return existing
    }

    private suspend fun findOrMoveImagePin(context: Context, path: String): PinPoolItem? {
        val file = File(path)
        if (!file.exists()) return null
        val bitmap = BitmapFactory.decodeFile(path) ?: return null
        return try {
            val hash = PinPoolStore.contentHashFor(bitmap)
            val candidates = PinPoolStore.loadPins(context)
                .filter { it.type == PinType.IMAGE && hash.isNotEmpty() && it.contentHash == hash }
            val existing = candidates.firstOrNull { it.resolvedCategory() == PinPoolCategory.GENERAL }
                ?: candidates.firstOrNull()
            if (existing != null) {
                if (existing.resolvedCategory() != PinPoolCategory.GENERAL) {
                    PinPoolStore.updateCategory(context, existing, PinPoolCategory.GENERAL)
                }
                existing
            } else {
                PinPoolStore.addImagePin(context, bitmap, PinPoolCategory.GENERAL, hash)
            }
        } finally {
            bitmap.recycle()
        }
    }


    private fun buildReminderTime(selectedDate: Long, hour: Int, minute: Int): Long {
        val utcCalendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = selectedDate
        }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, utcCalendar.get(Calendar.YEAR))
            set(Calendar.MONTH, utcCalendar.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utcCalendar.get(Calendar.DAY_OF_MONTH))
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!reminderScheduled && !isChangingConfigurations) {
            intent.getStringExtra(EXTRA_IMAGE_PATH)?.let { path ->
                runCatching { java.io.File(path).delete() }
            }
        }
    }

    private fun formatReminderTime(timeMillis: Long): String {
        return DateFormat.getDateTimeInstance(
            DateFormat.MEDIUM,
            DateFormat.SHORT
        ).format(Date(timeMillis))
    }

    companion object {
        private const val TAG = "FloatingReminder"
        private const val EXTRA_TEXT = "floating_reminder_text"
        private const val EXTRA_IMAGE_PATH = "floating_reminder_image_path"

        fun createIntent(context: Context, text: String?, imagePath: String?): Intent {
            return Intent(context, FloatingReminderActivity::class.java).apply {
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_IMAGE_PATH, imagePath)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
