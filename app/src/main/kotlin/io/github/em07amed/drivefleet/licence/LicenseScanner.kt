package io.github.em07amed.drivefleet.licence

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import android.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Reads the car licence photo through the scan service (a small server that holds the model key). On-device OCR
 * has no good Arabic and misreads the licence's Arabic-Indic digits, so a model reads it. The photo is sent once and is not kept.
 */
object LicenseScanner {
    private const val MAX_SIDE = 1400


    class ScanError(val reason: Reason, message: String? = null) : Exception(message) {
        enum class Reason { NO_KEY, NETWORK, NOT_A_LICENCE, LIMIT }
    }

    /** A random id for this install, so the proxy can limit scans per phone. Nothing else is sent about the phone. */
    private fun installId(ctx: Context): String {
        val p = ctx.getSharedPreferences("scan", Context.MODE_PRIVATE)
        return p.getString("install_id", null) ?: java.util.UUID.randomUUID().toString().also { p.edit().putString("install_id", it).apply() }
    }

    /** Sends the photo to the scan proxy, which holds the Gemini key. */
    private fun viaProxy(ctx: Context, jpeg: ByteArray): LicenseInfo {
        val conn = (URL(io.github.em07amed.drivefleet.BuildConfig.SCAN_URL.trimEnd('/') + "/scan").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "image/jpeg")
            setRequestProperty("x-app-token", io.github.em07amed.drivefleet.BuildConfig.SCAN_TOKEN)
            setRequestProperty("x-device-id", installId(ctx))
        }
        try {
            conn.outputStream.use { it.write(jpeg) }
            return when (conn.responseCode) {
                in 200..299 -> fromJson(JSONObject(conn.inputStream.bufferedReader().readText()))
                429 -> throw ScanError(ScanError.Reason.LIMIT)
                else -> throw ScanError(ScanError.Reason.NETWORK, "HTTP ${conn.responseCode}")
            }
        } catch (e: ScanError) {
            throw e
        } catch (e: Exception) {
            throw ScanError(ScanError.Reason.NETWORK, e.message)
        } finally {
            conn.disconnect()
        }
    }

    /** True when the app can read a licence with no key of the driver's own (the scan proxy). */
    fun hasProxy(): Boolean = io.github.em07amed.drivefleet.BuildConfig.SCAN_URL.isNotBlank()

    /** Blocking: call off the main thread. Sends the photo to the scan service and reads its answer. */
    fun read(ctx: Context, photo: Uri): LicenseInfo {
        if (!hasProxy()) throw ScanError(ScanError.Reason.NO_KEY)
        return viaProxy(ctx, shrink(ctx, photo))
    }

    private fun JSONObject.str(k: String) = optString(k, "").takeIf { it != "null" }?.trim().orEmpty()

    fun fromJson(o: JSONObject): LicenseInfo {
        val info = LicenseInfo(
            plate = LicenseInfo.westernDigits(o.str("plate")),
            make = o.str("make"),
            model = o.str("model"),
            year = LicenseInfo.number(o.str("year"))?.takeIf { it in 1950..2100 },
            body = o.str("body"),
            color = o.str("color"),
            cc = LicenseInfo.number(o.str("cc")),
            cylinders = LicenseInfo.number(o.str("cylinders")),
            fuel = o.str("fuel"),
            engineNo = LicenseInfo.westernDigits(o.str("engine_no")),
            chassisNo = LicenseInfo.westernDigits(o.str("chassis_no")),
            trafficUnit = o.str("traffic_unit"),
            issued = LicenseInfo.date(o.str("issued")),
            expires = LicenseInfo.date(o.str("expires")),
            inspectionYear = LicenseInfo.number(o.str("inspection_year"))?.takeIf { it in 2000..2100 },
        )
        if (info.expires == null && info.plate.isBlank() && info.make.isBlank()) throw ScanError(ScanError.Reason.NOT_A_LICENCE)
        return info
    }

    /** The photo, upright, at most [MAX_SIDE] px on its long side, as JPEG. */
    private fun shrink(ctx: Context, photo: Uri): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(photo)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bmp = ctx.contentResolver.openInputStream(photo)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw ScanError(ScanError.Reason.NOT_A_LICENCE, "unreadable photo")
        val turn = ctx.contentResolver.openInputStream(photo)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        val scale = MAX_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        if (turn != 0f || scale < 1f) {
            val m = Matrix().apply { if (scale < 1f) postScale(scale, scale); postRotate(turn) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }.toByteArray()
    }
}
