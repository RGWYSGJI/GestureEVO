package io.github.lumiagg.gestureevo.pin

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object PinTimeFormatter {
    private val DATE_FORMATTER =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    fun formatDate(createdAt: Long): String {
        if (createdAt <= 0L) return ""
        return Instant.ofEpochMilli(createdAt)
            .atZone(ZoneId.systemDefault())
            .format(DATE_FORMATTER)
    }
}
