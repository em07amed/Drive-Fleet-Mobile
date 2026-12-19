package io.github.em07amed.drivefleet.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EventTrackerTest {
    @Test fun speedingIsOneEventPerStretchWithTopSpeedAndLength() {
        val e = EventTracker()
        assertNull(e.speed(0, 80.0, 90))
        assertNull(e.speed(1_000, 95.0, 90))
        assertNull(e.speed(2_000, 104.0, 90))
        assertNull(e.speed(11_000, 99.0, 90))
        val d = e.speed(12_000, 85.0, 90)!!
        assertEquals(EventTracker.SPEEDING, d.type)
        assertEquals(1_000L, d.t)
        assertEquals(104.0, d.value!!, 0.0)
        assertEquals(10, d.durationSeconds)
    }

    @Test fun noLimitNoSpeeding() {
        val e = EventTracker()
        assertNull(e.speed(0, 150.0, null))
        assertEquals(emptyList<Detected>(), e.finish())
    }

    @Test fun idlingCountsOnlyFromThreeMinutes() {
        val e = EventTracker()
        for (s in 0..100) assertNull(e.engine(s * 1_000L, 800.0, 0.0))
        assertNull(e.engine(101_000, 800.0, 30.0)) // 100 s: too short
        assertEquals(0, e.idleSeconds)
        for (s in 200..400) e.engine(s * 1_000L, 750.0, 1.0)
        val d = e.engine(401_000, 2000.0, 20.0)!!
        assertEquals(EventTracker.IDLING, d.type)
        assertEquals(200, d.durationSeconds)
        assertEquals(200, e.idleSeconds)
    }

    @Test fun engineOffIsNotIdling() {
        val e = EventTracker()
        for (s in 0..400) e.engine(s * 1_000L, 0.0, 0.0)
        assertEquals(emptyList<Detected>(), e.finish())
    }

    @Test fun finishClosesOpenStretches() {
        val e = EventTracker()
        e.speed(0, 120.0, 90)
        e.speed(5_000, 120.0, 90)
        val all = e.finish()
        assertEquals(listOf(EventTracker.SPEEDING), all.map { it.type })
    }
}
