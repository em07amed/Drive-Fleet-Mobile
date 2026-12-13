package io.github.em07amed.drivefleet.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarHealthTest {
    private fun issue(k: CarHealth.Kind) = CarHealth.Issue(k, "x")

    @Test fun shortDipIsNotReported() {
        val s = CarHealth.Steady(60_000)
        val low = listOf(issue(CarHealth.Kind.NOT_CHARGING))
        assertTrue(s.filter(low, 0).isEmpty())
        assertTrue(s.filter(low, 30_000).isEmpty())
        assertTrue(s.filter(emptyList(), 31_000).isEmpty())
        assertTrue(s.filter(low, 70_000).isEmpty())
        assertEquals(low, s.filter(low, 130_000))
    }

    @Test fun checkEngineCountsAtOnce() {
        val s = CarHealth.Steady(60_000)
        val mil = listOf(issue(CarHealth.Kind.CHECK_ENGINE))
        assertEquals(mil, s.filter(mil, 0))
    }
}
