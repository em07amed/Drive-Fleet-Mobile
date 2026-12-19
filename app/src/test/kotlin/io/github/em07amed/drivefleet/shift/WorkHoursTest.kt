package io.github.em07amed.drivefleet.shift

import io.github.em07amed.drivefleet.sync.ShiftHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WorkHoursTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = ZonedDateTime.of(y, m, d, h, min, 0, 0, cairo).toInstant()

    // 2026-12-19 is a Saturday (ISO 6), 2026-12-18 a Friday (5).
    private val dayShift = ShiftHours("08:00", "17:00", listOf(6, 7, 1, 2, 3, 4))

    @Test fun insideAndOutsideDayShift() {
        assertTrue(WorkHours.isWorkTime(dayShift, cairo, at(2026, 12, 19, 8)))
        assertEquals(at(2026, 12, 19, 17), WorkHours.periodEnd(dayShift, cairo, at(2026, 12, 19, 12)))
        assertFalse(WorkHours.isWorkTime(dayShift, cairo, at(2026, 12, 19, 7, 59)))
        assertFalse(WorkHours.isWorkTime(dayShift, cairo, at(2026, 12, 19, 17)))
    }

    @Test fun dayOffIsNotWorkTime() {
        assertFalse(WorkHours.isWorkTime(dayShift, cairo, at(2026, 12, 18, 10)))
    }

    @Test fun nightShiftRunsPastMidnight() {
        val night = ShiftHours("22:00", "06:00", listOf(6))
        assertEquals(at(2026, 12, 20, 6), WorkHours.periodEnd(night, cairo, at(2026, 12, 19, 23)))
        // Sunday 02:00 belongs to Saturday's night shift.
        assertEquals(at(2026, 12, 20, 6), WorkHours.periodEnd(night, cairo, at(2026, 12, 20, 2)))
        assertNull(WorkHours.periodEnd(night, cairo, at(2026, 12, 20, 23)))
    }

    @Test fun noHoursSetMeansAnyTime() {
        assertTrue(WorkHours.isWorkTime(null, cairo, at(2026, 12, 18, 3)))
    }
}
