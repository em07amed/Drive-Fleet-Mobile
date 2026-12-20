package io.github.em07amed.drivefleet.trips

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.util.Log
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.crash.CrashMonitor
import io.github.em07amed.drivefleet.obd.ObdLink
import io.github.em07amed.drivefleet.service.OilChange
import kotlin.math.roundToInt

/**
 * Records drives from the phone's GPS while OBD is on: a drive starts above 8 km/h and ends after
 * two minutes at a standstill (not just a red light). Fuel comes from the adapter's fuel flow.
 */
class TripRecorder(
    private val ctx: Context,
    private val listener: TripListener? = null,
    /** The company speed limit during a shift; null = no limit set. */
    private val speedLimitKmh: Int? = null,
    /** Standing still this long ends the trip. */
    private val endStillMs: Long = 120_000,
) : LocationListener {
    private var trip: Trip? = null
    private var speeding = false

    /** True while a drive is being recorded. */
    val driving: Boolean get() = trip != null
    private var stillSince = 0L
    private var fuelAt = 0L
    private var started = false

    @SuppressLint("MissingPermission")
    fun start() {
        if (started) return
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Log.i("TripRecorder", "no location permission, trips are not recorded")
            return
        }
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return
        runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, this, Looper.getMainLooper()) }
            .onSuccess { started = true }
            .onFailure { Log.w("TripRecorder", "GPS unavailable: $it") }
    }

    fun stop() {
        if (started) runCatching { ctx.getSystemService(LocationManager::class.java)?.removeUpdates(this) }
        started = false
        finish()
    }

    override fun onLocationChanged(l: Location) {
        if (!l.hasSpeed()) return
        // A fix worse than 50 m is not used (DRIVE-18 "GPS").
        if (l.hasAccuracy() && l.accuracy > 50f) return
        val now = System.currentTimeMillis()
        val kmh = l.speed * 3.6
        CrashMonitor.onSpeed(now, kmh, LatLon(l.latitude, l.longitude))
        listener?.onFix(l, kmh, now)
        if (trip == null && kmh > 8) trip = Trip(now).also { listener?.onTripStarted(it) }
        val t = trip ?: return
        if (kmh >= 2) {
            val over = speedLimitKmh != null && kmh > speedLimitKmh
            if (over && !speeding) t.overLimit()
            speeding = over
            t.add(LatLon(l.latitude, l.longitude), kmh, now, over)
            t.lastHarshRate?.let { listener?.onHarsh(it < 0, now, kotlin.math.abs(it)) }
            stillSince = 0L
        } else if (stillSince == 0L) stillSince = now
        val obd = ObdLink.latest
        val lph = obd.lph
        if (obd.connected && lph != null && fuelAt != 0L) t.addFuel(lph, (now - fuelAt) / 1000.0)
        fuelAt = if (obd.connected && lph != null) now else 0L
        if (stillSince != 0L && now - stillSince >= endStillMs) finish()
    }

    private fun finish() {
        val t = trip ?: return
        trip = null
        stillSince = 0L
        fuelAt = 0L
        speeding = false
        listener?.onTripEnded(t)
        if (!t.worthSummary) return
        OilChange.addDriven(ctx, t.meters, t.startedAt)
        val cost = TripStats.cost(t.litres, Prefs.fuelPrice(ctx))
        runCatching {
            TripLog.add(
                ctx,
                TripRecord(
                    t.startedAt, t.endedAt, t.meters, t.maxKmh.roundToInt(), t.overCount, t.litres, cost,
                    t.harshBrakes, t.harshAccels, (t.overMs / 1000).toInt(),
                ),
            )
        }.onFailure { Log.w("TripRecorder", "trip log failed: $it") }
    }
}
