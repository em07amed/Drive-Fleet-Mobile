package io.github.em07amed.drivefleet.shift

import io.github.em07amed.drivefleet.sync.ShiftHours
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The work hours the manager set, in the company's time zone (DRIVE-28, DRIVE-37). A shift that ends
 * before it starts ("22:00" to "06:00") runs past midnight. Tracking may run [graceMs] past the end
 * to finish a drive.
 */
object WorkHours {
    const val GRACE_MS = 30 * 60_000L

    private fun time(s: String): LocalTime? = runCatching { LocalTime.parse(s) }.getOrNull()

    /** The end of the work period that [now] falls in, or null when [now] is outside work hours. */
    fun periodEnd(h: ShiftHours, zone: ZoneId, now: Instant): Instant? {
        val start = time(h.start) ?: return null
        val end = time(h.end) ?: return null
        val local = ZonedDateTime.ofInstant(now, zone)
        // A period that started today, or one that started yesterday and runs past midnight.
        for (daysBack in 0L..1L) {
            val day = local.toLocalDate().minusDays(daysBack)
            if (day.dayOfWeek.value !in h.days) continue
            val from = ZonedDateTime.of(day, start, zone)
            val to = if (end > start) ZonedDateTime.of(day, end, zone) else ZonedDateTime.of(day.plusDays(1), end, zone)
            if (!local.isBefore(from) && local.isBefore(to)) return to.toInstant()
        }
        return null
    }

    fun isWorkTime(h: ShiftHours?, zone: ZoneId, now: Instant): Boolean = h == null || periodEnd(h, zone, now) != null

    fun zone(id: String?): ZoneId = runCatching { ZoneId.of(id ?: "Africa/Cairo") }.getOrDefault(ZoneId.of("Africa/Cairo"))
}
