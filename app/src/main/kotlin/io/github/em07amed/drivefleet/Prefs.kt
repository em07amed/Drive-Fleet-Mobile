package io.github.em07amed.drivefleet

import android.content.Context

/** The few settings the app keeps, in one SharedPreferences file. */
object Prefs {
    private fun p(ctx: Context) = ctx.getSharedPreferences("drive_fleet", Context.MODE_PRIVATE)

    /** The driver chose to use the app on their own, without a company account. */
    fun personal(ctx: Context): Boolean = p(ctx).getBoolean("personal", false)
    fun setPersonal(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("personal", on).apply()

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

    // Fuel grade (80 / 92 / 95 / diesel) and the prices read from the price file.
    fun fuelGrade(ctx: Context): String = p(ctx).getString("fuel_grade", null) ?: "92"
    fun setFuelGrade(ctx: Context, grade: String) = p(ctx).edit().putString("fuel_grade", grade).apply()
    /** True once the driver typed their own price; picking a grade turns it off again. */
    fun fuelManual(ctx: Context): Boolean = p(ctx).getBoolean("fuel_manual", false)
    fun setFuelManual(ctx: Context, on: Boolean) = p(ctx).edit().putBoolean("fuel_manual", on).apply()
    fun fuelPricesJson(ctx: Context): String? = p(ctx).getString("fuel_prices", null)
    fun fuelPricesAt(ctx: Context): Long = p(ctx).getLong("fuel_prices_at", 0L)
    fun setFuelPrices(ctx: Context, json: String) = p(ctx).edit().putString("fuel_prices", json).putLong("fuel_prices_at", System.currentTimeMillis()).apply()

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

    // The car, as its licence says.
    fun license(ctx: Context): io.github.em07amed.drivefleet.licence.LicenseInfo? {
        val raw = p(ctx).getString("car_license", null) ?: return null
        return runCatching {
            val o = org.json.JSONObject(raw)
            fun s(k: String) = o.optString(k, "")
            fun n(k: String) = if (o.has(k) && !o.isNull(k)) o.optInt(k) else null
            io.github.em07amed.drivefleet.licence.LicenseInfo(
                plate = s("plate"), make = s("make"), model = s("model"), year = n("year"), body = s("body"),
                color = s("color"), cc = n("cc"), cylinders = n("cylinders"), fuel = s("fuel"),
                engineNo = s("engine_no"), chassisNo = s("chassis_no"), trafficUnit = s("traffic_unit"),
                issued = io.github.em07amed.drivefleet.licence.LicenseInfo.date(s("issued")),
                expires = io.github.em07amed.drivefleet.licence.LicenseInfo.date(s("expires")),
                inspectionYear = n("inspection_year"),
            )
        }.getOrNull()
    }

    fun setLicense(ctx: Context, l: io.github.em07amed.drivefleet.licence.LicenseInfo) {
        val o = org.json.JSONObject()
            .put("plate", l.plate).put("make", l.make).put("model", l.model).put("year", l.year ?: org.json.JSONObject.NULL)
            .put("body", l.body).put("color", l.color).put("cc", l.cc ?: org.json.JSONObject.NULL)
            .put("cylinders", l.cylinders ?: org.json.JSONObject.NULL).put("fuel", l.fuel)
            .put("engine_no", l.engineNo).put("chassis_no", l.chassisNo).put("traffic_unit", l.trafficUnit)
            .put("issued", l.issued?.toString() ?: "").put("expires", l.expires?.toString() ?: "")
            .put("inspection_year", l.inspectionYear ?: org.json.JSONObject.NULL)
        p(ctx).edit().putString("car_license", o.toString()).apply()
    }

    fun carDate(ctx: Context, d: io.github.em07amed.drivefleet.licence.CarDate): java.time.LocalDate? =
        io.github.em07amed.drivefleet.licence.CarDate.parse(p(ctx).getString(d.key, null))

    fun setCarDate(ctx: Context, d: io.github.em07amed.drivefleet.licence.CarDate, date: java.time.LocalDate?) {
        p(ctx).edit().apply { if (date == null) remove(d.key) else putString(d.key, date.toString()) }.apply()
    }
}
