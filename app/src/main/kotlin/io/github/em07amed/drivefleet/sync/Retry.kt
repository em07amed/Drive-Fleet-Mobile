package io.github.em07amed.drivefleet.sync

/** Wait before the next try: 5 s, 10 s, 20 s … then every 5 minutes. */
object Retry {
    const val FIRST_MS = 5_000L
    const val MAX_MS = 5 * 60_000L

    fun delayMs(tries: Int): Long {
        if (tries <= 0) return 0
        val shift = (tries - 1).coerceAtMost(10)
        return (FIRST_MS shl shift).coerceAtMost(MAX_MS)
    }
}
