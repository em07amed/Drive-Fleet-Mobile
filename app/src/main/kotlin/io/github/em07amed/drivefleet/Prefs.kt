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

    /** The car's own odometer as OBD last read it, km; null when the car never gave it. */
    fun odometerKm(ctx: Context): Double? = p(ctx).getFloat("odometer_km", -1f).takeIf { it >= 0 }?.toDouble()
    fun setOdometerKm(ctx: Context, km: Double) = p(ctx).edit().putFloat("odometer_km", km.toFloat()).apply()
}
