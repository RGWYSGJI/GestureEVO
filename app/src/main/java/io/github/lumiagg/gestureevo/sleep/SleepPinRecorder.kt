package io.github.lumiagg.gestureevo.sleep

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import io.github.lumiagg.gestureevo.R
import io.github.lumiagg.gestureevo.pin.PinPoolCategory
import io.github.lumiagg.gestureevo.pin.PinPoolStore
import io.github.lumiagg.gestureevo.utils.readKey
import io.github.lumiagg.gestureevo.utils.settingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Tracks nightly sleep from screen off/on events and writes one summary into the
 * pin pool auto-save collection per night.
 *
 * Rules:
 * - A session starts on the first screen-off between 22:00 and 09:00.
 * - A single screen-off longer than four hours means the user fell asleep.
 * - After 06:00 the first unlock of that session writes the summary into the pin
 *   pool (createdAt of the pin is therefore the wake-up time).
 */
object SleepPinRecorder {

    const val KEY_ENABLED = "sleep_tracking_enabled"

    private const val NIGHT_WINDOW_START_HOUR = 22
    private const val NIGHT_WINDOW_END_HOUR = 9
    private const val MORNING_START_HOUR = 6
    private const val ASLEEP_THRESHOLD_MS = 4 * 60 * 60 * 1000L
    private const val MIN_WAKE_AWAY_MS = 60 * 1000L
    private const val MAX_SESSION_AGE_MS = 20 * 60 * 60 * 1000L

    private const val KEY_SESSION_NIGHT = "sleep_session_night"
    private const val KEY_SESSION_FIRST_OFF = "sleep_session_first_off"
    private const val KEY_SESSION_LAST_OFF = "sleep_session_last_off"
    private const val KEY_SESSION_MAX_OFF = "sleep_session_max_off"
    private const val KEY_SESSION_WAKE_COUNT = "sleep_session_wake_count"
    private const val KEY_SESSION_REPORTED = "sleep_session_reported"

    private data class Session(
        val night: String,
        val firstOff: Long,
        var lastOff: Long,
        var maxOff: Long = 0L,
        var wakeCount: Int = 0,
        var reported: Boolean = false,
    )

    suspend fun onScreenOff(context: Context, now: Long = System.currentTimeMillis()) {
        if (!isEnabled(context)) return
        if (!isNightHour(hourOf(now))) return
        val appContext = context.applicationContext
        val existing = readSession(appContext)
        val session = if (existing == null || existing.reported ||
            now - existing.firstOff > MAX_SESSION_AGE_MS
        ) {
            Session(night = nightKey(now), firstOff = now, lastOff = now)
        } else {
            existing.apply { lastOff = now }
        }
        writeSession(appContext, session)
    }

    suspend fun onUserPresent(context: Context, now: Long = System.currentTimeMillis()) {
        if (!isEnabled(context)) return
        val appContext = context.applicationContext
        val session = readSession(appContext) ?: return
        if (session.reported) return
        if (now - session.firstOff > MAX_SESSION_AGE_MS) return

        val awayMs = (now - session.lastOff).coerceAtLeast(0L)
        if (awayMs > session.maxOff) session.maxOff = awayMs

        val hour = hourOf(now)
        if (hour < MORNING_START_HOUR && awayMs >= MIN_WAKE_AWAY_MS &&
            awayMs < ASLEEP_THRESHOLD_MS
        ) {
            session.wakeCount += 1
        }

        if (hour >= MORNING_START_HOUR && session.maxOff >= ASLEEP_THRESHOLD_MS) {
            val text = buildPinText(appContext, session, now)
            PinPoolStore.addTextPin(
                context = appContext,
                text = text,
                category = PinPoolCategory.SCREEN_CONTENT,
            )
            session.reported = true
        }
        writeSession(appContext, session)
    }

    private fun buildPinText(context: Context, session: Session, wakeAt: Long): String {
        val sleepTime = formatTime(session.firstOff)
        val wakeTime = formatTime(wakeAt)
        val wakePhrase = if (hourOf(wakeAt) < 12) {
            context.getString(R.string.sleep_wake_morning, wakeTime)
        } else {
            wakeTime
        }
        val duration = formatDuration(context, wakeAt - session.firstOff)
        return if (session.wakeCount > 0) {
            context.getString(
                R.string.sleep_pin_text_with_wakes,
                sleepTime,
                wakePhrase,
                duration,
                session.wakeCount,
            )
        } else {
            context.getString(R.string.sleep_pin_text, sleepTime, wakePhrase, duration)
        }
    }

    private fun formatTime(epochMillis: Long): String =
        SimpleDateFormat("H:mm", Locale.ROOT).format(Date(epochMillis))

    private fun formatDuration(context: Context, durationMs: Long): String {
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours <= 0L -> context.getString(R.string.sleep_duration_minutes, minutes.toInt())
            minutes == 0L -> context.getString(R.string.sleep_duration_hours, hours.toInt())
            else -> context.getString(
                R.string.sleep_duration_hours_minutes,
                hours.toInt(),
                minutes.toInt(),
            )
        }
    }

    private fun nightKey(now: Long): String {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            if (get(Calendar.HOUR_OF_DAY) < 12) {
                add(Calendar.DAY_OF_MONTH, -1)
            }
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(calendar.time)
    }

    private fun hourOf(now: Long): Int =
        Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)

    private fun isNightHour(hour: Int): Boolean =
        hour >= NIGHT_WINDOW_START_HOUR || hour <= NIGHT_WINDOW_END_HOUR

    private suspend fun isEnabled(context: Context): Boolean =
        context.settingsStore.readKey(KEY_ENABLED, true)

    private suspend fun readSession(context: Context): Session? = withContext(Dispatchers.IO) {
        val preferences = context.settingsStore.data.first()
        val night = preferences.readKey(KEY_SESSION_NIGHT, "")
        if (night.isBlank()) {
            return@withContext null
        }
        Session(
            night = night,
            firstOff = preferences.readKey(KEY_SESSION_FIRST_OFF, 0L),
            lastOff = preferences.readKey(KEY_SESSION_LAST_OFF, 0L),
            maxOff = preferences.readKey(KEY_SESSION_MAX_OFF, 0L),
            wakeCount = preferences.readKey(KEY_SESSION_WAKE_COUNT, 0),
            reported = preferences.readKey(KEY_SESSION_REPORTED, false),
        )
    }

    private suspend fun writeSession(context: Context, session: Session) {
        withContext(Dispatchers.IO) {
            context.settingsStore.edit { preferences ->
                preferences[stringPreferencesKey(KEY_SESSION_NIGHT)] = session.night
                preferences[longPreferencesKey(KEY_SESSION_FIRST_OFF)] = session.firstOff
                preferences[longPreferencesKey(KEY_SESSION_LAST_OFF)] = session.lastOff
                preferences[longPreferencesKey(KEY_SESSION_MAX_OFF)] = session.maxOff
                preferences[intPreferencesKey(KEY_SESSION_WAKE_COUNT)] = session.wakeCount
                preferences[booleanPreferencesKey(KEY_SESSION_REPORTED)] = session.reported
            }
        }
    }
}
