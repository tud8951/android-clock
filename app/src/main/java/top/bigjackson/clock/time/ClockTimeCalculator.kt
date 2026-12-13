package top.bigjackson.clock.time

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ClockDisplayTime(
    val timeText: String,
    val amPmText: String,
    val dateText: String
)

data class SyncAnchor(
    val networkTimeMillis: Long,
    val elapsedRealtimeMillis: Long,
    val offsetFromSystemMillis: Long,
    val roundTripDelayMillis: Long,
    val serverHost: String
) {
    fun currentTimeMillis(nowElapsedRealtimeMillis: Long): Long {
        val elapsedDelta = (nowElapsedRealtimeMillis - elapsedRealtimeMillis).coerceAtLeast(0L)
        return networkTimeMillis + elapsedDelta
    }
}

object ClockTimeCalculator {

    fun computeDisplayTime(
        epochMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        locale: Locale = Locale.getDefault(),
        use24Hour: Boolean = true
    ): ClockDisplayTime {
        val calendar = Calendar.getInstance(timeZone, locale).apply {
            timeInMillis = epochMillis
        }

        val second = calendar.get(Calendar.SECOND)
        val minute = calendar.get(Calendar.MINUTE)
        val hour24 = calendar.get(Calendar.HOUR_OF_DAY)

        val displayHour = if (use24Hour) {
            hour24
        } else {
            val h12 = calendar.get(Calendar.HOUR)
            if (h12 == 0) 12 else h12
        }

        val timeText = String.format(Locale.US, "%02d:%02d:%02d", displayHour, minute, second)
        val amPmText = if (use24Hour) {
            ""
        } else {
            if (calendar.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
        }

        val pattern = if (locale.language == "zh") {
            "yyyy年M月d日 EEEE"
        } else {
            "EEE, MMM d, yyyy"
        }
        val dateFormat = SimpleDateFormat(pattern, locale).apply {
            this.timeZone = timeZone
        }
        val dateText = dateFormat.format(Date(epochMillis))

        return ClockDisplayTime(
            timeText = timeText,
            amPmText = amPmText,
            dateText = dateText
        )
    }

    fun millisUntilNextSecond(epochMillis: Long): Long {
        val mod = ((epochMillis % 1000L) + 1000L) % 1000L
        return (1000L - mod).coerceIn(1L, 1000L)
    }

    fun formatOffsetLabel(offsetMillis: Long): String {
        val sign = if (offsetMillis >= 0) "+" else "-"
        val absMs = kotlin.math.abs(offsetMillis)
        return if (absMs < 1000L) {
            "${sign}${absMs}ms"
        } else {
            val seconds = absMs / 1000.0
            String.format(Locale.US, "%s%.2fs", sign, seconds)
        }
    }
}
