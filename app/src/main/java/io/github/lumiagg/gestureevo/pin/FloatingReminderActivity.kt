package io.github.lumiagg.gestureevo.pin

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.utils.NotificationPermissionUtils
import io.github.lumiagg.gestureevo.utils.ToastHelper
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/**
 * Transparent host for the same Material date/time pickers used by the Pin pool.
 * It schedules a reminder for a floating text or image pin without adding a Pin row.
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
            reminderScheduled = true
            PinPoolReminderManager.scheduleFloating(
                applicationContext,
                intent.getStringExtra(EXTRA_TEXT),
                intent.getStringExtra(EXTRA_IMAGE_PATH),
                triggerAt
            )
            ToastHelper.showInUIThread(
                this,
                getString(R.string.pin_pool_reminder_scheduled, formatReminderTime(triggerAt))
            )
            finish()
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
