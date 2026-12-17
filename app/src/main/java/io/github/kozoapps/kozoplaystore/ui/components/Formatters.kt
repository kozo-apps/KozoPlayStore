package io.github.kozoapps.kozoplaystore.ui.components

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object UiFormatters {
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())

    private val timeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())

    private val dateTimeFormatter: DateTimeFormatter =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())

    fun formatIsoDate(isoString: String?): String {
        if (isoString.isNullOrBlank()) return "Unknown date"
        return runCatching {
            dateFormatter.format(Instant.parse(isoString))
        }.getOrElse { isoString.take(10) }
    }

    fun formatEpochSecondsAsResetTime(epochSeconds: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (epochSeconds <= 0L) return "Unknown"
        val instant = Instant.ofEpochSecond(epochSeconds)
        val clockTime = timeFormatter.format(instant)
        val diffSeconds = epochSeconds - (nowMillis / 1000L)
        return if (diffSeconds <= 0L) {
            "Resetting now ($clockTime)"
        } else {
            val minutes = (diffSeconds + 59) / 60
            "Resets in ${minutes}m ($clockTime)"
        }
    }

    fun formatEpochMillis(epochMillis: Long): String {
        if (epochMillis <= 0L) return "Never"
        return dateTimeFormatter.format(Instant.ofEpochMilli(epochMillis))
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }
}
