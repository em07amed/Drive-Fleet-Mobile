package io.github.em07amed.drivefleet.service

import android.content.Context
import io.github.em07amed.drivefleet.Prefs

/**
 * Oil-change reminder from the kilometres driven: the odometer comes from the car (OBD) when it
 * gives one, else the driver enters it once; each drive adds its distance in between.
 */
object OilChange {
    private fun p(ctx: Context) = ctx.getSharedPreferences("drive_fleet_service", Context.MODE_PRIVATE)

    /** The odometer now: what was entered or read, plus what was driven since. Null until it is known. */
    fun odometerKm(ctx: Context): Double? {
        val set = Prefs.serviceOdometer(ctx) ?: return null
        return set + p(ctx).getFloat("driven_since_odo_m", 0f) / 1000.0
    }

    /** Adds a drive's distance, unless the car's odometer was read during that drive: then it already counts it. */
    fun addDriven(ctx: Context, meters: Double, startedAt: Long) {
        val sp = p(ctx)
        if (sp.getLong("odo_obd_at", 0) >= startedAt) return
        sp.edit().putFloat("driven_since_odo_m", sp.getFloat("driven_since_odo_m", 0f) + meters.toFloat()).apply()
    }

    /** The driver typed a new odometer reading: count from there. */
    fun odometerSet(ctx: Context) {
        p(ctx).edit().putFloat("driven_since_odo_m", 0f).apply()
    }

    /** The car's odometer as OBD read it: it replaces the typed one. */
    fun fromObd(ctx: Context, km: Double) {
        Prefs.setServiceOdometer(ctx, km)
        p(ctx).edit().putFloat("driven_since_odo_m", 0f).putLong("odo_obd_at", System.currentTimeMillis()).apply()
    }

    /** When OBD last read the odometer, ms; 0 when it never did. */
    fun obdAt(ctx: Context): Long = p(ctx).getLong("odo_obd_at", 0)

    /** Kilometres left to the next oil change, or null when the odometer or the last change isn't set. */
    fun remaining(ctx: Context): Double? {
        val odo = odometerKm(ctx) ?: return null
        val next = nextKm(ctx) ?: return null
        return next - odo
    }

    /** Where the next oil change is due, km: the driver's own figure, else the last change + the interval. */
    fun nextKm(ctx: Context): Double? =
        Maintenance.nextOilKm(Prefs.serviceLastOilKm(ctx), Prefs.serviceOilIntervalKm(ctx), Prefs.serviceNextOilKm(ctx))
}
