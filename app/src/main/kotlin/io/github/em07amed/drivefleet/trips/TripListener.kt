package io.github.em07amed.drivefleet.trips

import android.location.Location

/** Who else wants to know about the drive as it happens: the fleet recorder during a shift. */
interface TripListener {
    /** Every GPS fix with a speed, inside a trip or not. */
    fun onFix(l: Location, kmh: Double, at: Long)
    fun onHarsh(braking: Boolean, at: Long, kmhPerSecond: Double)
    fun onTripStarted(trip: Trip)
    /** Every trip that ends, short ones included: the server was told it started. */
    fun onTripEnded(trip: Trip)
}
