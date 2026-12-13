package io.github.em07amed.drivefleet

import android.content.Context

/** The few settings the app keeps, in one SharedPreferences file. */
object Prefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("drive_fleet", Context.MODE_PRIVATE)

    fun obdEnabled(ctx: Context): Boolean = p(ctx).getBoolean("obd_enabled", false)
    fun setObdEnabled(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("obd_enabled", on).apply()

    fun obdDevice(ctx: Context): String? = p(ctx).getString("obd_device", null)
    fun setObdDevice(ctx: Context, address: String?) = p(ctx).edit().putString("obd_device", address).apply()

    /** Engine size in litres, for the fuel-flow estimate when the car gives no flow itself. */
    fun displacement(ctx: Context): Double =
        p(ctx).getString("obd_displacement", null)?.toDoubleOrNull()?.takeIf { it in 0.5..8.0 } ?: 1.6
    fun setDisplacement(ctx: Context, litres: Double) =
        p(ctx).edit().putString("obd_displacement", String.format(java.util.Locale.US, "%.3f", litres)).apply()

    /** Price of a litre of fuel, for the cost of each drive; 0 = not set. */
    fun fuelPrice(ctx: Context): Double = p(ctx).getFloat("fuel_price", 0f).toDouble()
    fun setFuelPrice(ctx: Context, price: Double) = p(ctx).edit().putFloat("fuel_price", price.toFloat()).apply()

    // Crash detection: off until the driver turns it on and gives a number.
    fun crashDetect(ctx: Context): Boolean = p(ctx).getBoolean("crash_detect", false)
    fun setCrashDetect(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("crash_detect", on).apply()
    fun crashContact(ctx: Context): String? = p(ctx).getString("crash_contact", null)?.trim()
    fun setCrashContact(ctx: Context, number: String) = p(ctx).edit().putString("crash_contact", number.trim()).apply()

    // Maintenance: the odometer (typed, or read from the car), the last oil change and the interval.
    fun serviceOdometer(ctx: Context): Double? =
        p(ctx).getString("service_odometer", null)?.toDoubleOrNull()?.takeIf { it >= 0 }
    fun setServiceOdometer(ctx: Context, km: Double) = p(ctx).edit().putString("service_odometer", km.toLong().toString()).apply()
    fun serviceLastOilKm(ctx: Context): Double? =
        p(ctx).getString("service_last_oil", null)?.toDoubleOrNull()?.takeIf { it >= 0 }
    fun setServiceLastOilKm(ctx: Context, km: Double) = p(ctx).edit().putString("service_last_oil", km.toLong().toString()).apply()
    fun serviceOilIntervalKm(ctx: Context): Double =
        p(ctx).getString("service_oil_interval", null)?.toDoubleOrNull()?.takeIf { it >= 500 } ?: 10000.0
    /** Where the driver says the next oil change is due, km; null means last change + interval. */
    fun serviceNextOilKm(ctx: Context): Double? =
        p(ctx).getString("service_next_oil", null)?.toDoubleOrNull()?.takeIf { it > 0 }
    fun setServiceNextOilKm(ctx: Context, km: Double?) {
        p(ctx).edit().apply { if (km == null) remove("service_next_oil") else putString("service_next_oil", km.toLong().toString()) }.apply()
    }
}
