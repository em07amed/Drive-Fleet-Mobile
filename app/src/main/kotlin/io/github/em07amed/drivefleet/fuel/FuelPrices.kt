package io.github.em07amed.drivefleet.fuel

import android.content.Context
import io.github.em07amed.drivefleet.Prefs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pump prices in Egypt (EGP per litre). The app reads fuel-prices.json from the repo, so a price change is one edit there;
 * until it has been read (or when offline) the prices built in below are used.
 */
object FuelPrices {
    const val URL_JSON = "https://raw.githubusercontent.com/em07amed/Drive-Fleet-Mobile/main/fuel-prices.json"
    val GRADES = listOf("80", "92", "95", "diesel")
    const val DEFAULT_GRADE = "92"
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** Prices as of 10 Dec 2026. */
    val BUILT_IN = mapOf("80" to 22.75, "92" to 24.50, "95" to 26.50, "diesel" to 22.50)

    /** What the licence's fuel line says: "diesel" for سولار/ديزل, "petrol" for بنزين, null when blank or unknown. */
    fun kindOf(licenceFuel: String?): String? {
        val s = licenceFuel?.trim().orEmpty()
        return when {
            s.contains("سولار") || s.contains("ديزل") || s.contains("diesel", true) -> "diesel"
            s.contains("بنزين") || s.contains("petrol", true) || s.contains("gasoline", true) -> "petrol"
            else -> null
        }
    }

    /** The grades the driver can pick for a licence fuel kind: only diesel, only the petrols, or all when unknown. */
    fun gradesFor(kind: String?): List<String> = when (kind) {
        "diesel" -> listOf("diesel")
        "petrol" -> GRADES - "diesel"
        else -> GRADES
    }

    /** The prices in [json], only the known grades with a sensible value. */
    fun parse(json: String): Map<String, Double> {
        val o = JSONObject(json)
        return GRADES.mapNotNull { g -> o.optDouble(g, Double.NaN).takeIf { it in 1.0..500.0 }?.let { g to it } }.toMap()
    }

    /** The price for [grade] from [prices], falling back to the built-in one. */
    fun priceOf(prices: Map<String, Double>, grade: String): Double = prices[grade] ?: BUILT_IN[grade] ?: BUILT_IN.getValue(DEFAULT_GRADE)

    /** The last prices read (or the built-in ones). */
    fun current(ctx: Context): Map<String, Double> {
        val raw = Prefs.fuelPricesJson(ctx) ?: return BUILT_IN
        return runCatching { parse(raw) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: BUILT_IN
    }

    /** Blocking: call off the main thread. Reads the price file at most once a day unless [force]; true when new prices were stored. */
    fun refresh(ctx: Context, force: Boolean = false): Boolean {
        if (!force && System.currentTimeMillis() - Prefs.fuelPricesAt(ctx) < DAY_MS) return false
        val conn = (URL(URL_JSON).openConnection() as HttpURLConnection).apply { connectTimeout = 10_000; readTimeout = 15_000 }
        return try {
            if (conn.responseCode !in 200..299) return false
            val text = conn.inputStream.bufferedReader().readText()
            if (parse(text).isEmpty()) return false
            Prefs.setFuelPrices(ctx, text)
            true
        } catch (e: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    /** Sets the stored price to the chosen grade's current price, unless the driver typed their own. */
    fun apply(ctx: Context) {
        if (Prefs.fuelManual(ctx)) return
        Prefs.setFuelPrice(ctx, priceOf(current(ctx), Prefs.fuelGrade(ctx)))
    }
}
