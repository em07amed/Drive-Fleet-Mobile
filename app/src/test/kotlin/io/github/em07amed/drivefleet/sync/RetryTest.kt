package io.github.em07amed.drivefleet.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class RetryTest {
    @Test fun doublesFromFiveSecondsUpToFiveMinutes() {
        assertEquals(0L, Retry.delayMs(0))
        assertEquals(5_000L, Retry.delayMs(1))
        assertEquals(10_000L, Retry.delayMs(2))
        assertEquals(20_000L, Retry.delayMs(3))
        assertEquals(160_000L, Retry.delayMs(6))
        assertEquals(300_000L, Retry.delayMs(7))
        assertEquals(300_000L, Retry.delayMs(500))
    }
}
