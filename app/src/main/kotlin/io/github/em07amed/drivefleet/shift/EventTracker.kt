package io.github.em07amed.drivefleet.shift

/** An event found while driving, before it gets a place and an id. */
data class Detected(val type: String, val t: Long, val value: Double?, val durationSeconds: Int?)

/**
 * Speeding stretches and idling, from one reading a second (DRIVE-18 "Events recorded in a trip").
 * Speeding is reported when the stretch ends, with its top speed and length; idling (engine on,
 * standing still) when it ends and lasted at least [idleMinMs]. Pure, so it is tested on the JVM.
 */
class EventTracker(private val idleMinMs: Long = 180_000) {
    private var overSince = 0L
    private var overMax = 0.0
    private var overLast = 0L
    private var idleSince = 0L
    private var idleLast = 0L

    /** Seconds spent idling in stretches long enough to count, for the trip summary. */
    var idleSeconds = 0
        private set

    fun speed(now: Long, kmh: Double, limitKmh: Int?): Detected? {
        val over = limitKmh != null && limitKmh > 0 && kmh > limitKmh
        if (over) {
            if (overSince == 0L) { overSince = now; overMax = 0.0 }
            overMax = maxOf(overMax, kmh)
            overLast = now
            return null
        }
        return endSpeeding()
    }

    /** [rpm] from the adapter (null without one) and [kmh] from GPS. */
    fun engine(now: Long, rpm: Double?, kmh: Double?): Detected? {
        val idle = rpm != null && rpm > 300 && (kmh ?: 0.0) < 2
        if (idle) {
            if (idleSince == 0L) idleSince = now
            idleLast = now
            return null
        }
        return endIdle()
    }

    /** True while the speed is over the limit. */
    val speeding: Boolean get() = overSince != 0L

    /** Closes open stretches, at the end of a trip. */
    fun finish(): List<Detected> = listOfNotNull(endSpeeding(), endIdle())

    private fun endSpeeding(): Detected? {
        if (overSince == 0L) return null
        val d = Detected(SPEEDING, overSince, overMax, ((overLast - overSince) / 1000).toInt().coerceAtLeast(1))
        overSince = 0L
        return d
    }

    private fun endIdle(): Detected? {
        if (idleSince == 0L) return null
        val ms = idleLast - idleSince
        val start = idleSince
        idleSince = 0L
        if (ms < idleMinMs) return null
        idleSeconds += (ms / 1000).toInt()
        return Detected(IDLING, start, null, (ms / 1000).toInt())
    }

    companion object {
        const val HARSH_BRAKE = "HARSH_BRAKE"
        const val HARSH_ACCEL = "HARSH_ACCEL"
        const val SPEEDING = "SPEEDING"
        const val IDLING = "IDLING"
        const val FAULT = "FAULT"
        const val TRACKING_GAP = "TRACKING_GAP"
    }
}
