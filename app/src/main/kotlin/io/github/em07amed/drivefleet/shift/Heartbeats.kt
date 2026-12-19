package io.github.em07amed.drivefleet.shift

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import io.github.em07amed.drivefleet.BuildConfig
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.obd.ObdLink
import io.github.em07amed.drivefleet.sync.ApiJson
import io.github.em07amed.drivefleet.sync.Heartbeat
import io.github.em07amed.drivefleet.sync.Sync

/**
 * The once-a-minute "still here" with what the dashboard needs to explain a quiet phone (DRIVE-31).
 * Sent straight away, not queued: an old heartbeat is worth nothing.
 */
object Heartbeats {
    @SuppressLint("MissingPermission")
    fun send(ctx: Context, shift: ShiftManager.Current) {
        if (!Session.api.configured) return
        val granted = { p: String -> ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED }
        val btAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || granted(Manifest.permission.BLUETOOTH_CONNECT)
        val bluetooth = when {
            !btAllowed -> "NO_PERMISSION"
            ObdLink.latest.connected -> "CONNECTED"
            ctx.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled != true -> "OFF"
            else -> "SEARCHING"
        }
        val lm = ctx.getSystemService(LocationManager::class.java)
        val locAllowed = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        val last = if (locAllowed) runCatching { lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull() else null
        val gps = when {
            !locAllowed -> "NO_PERMISSION"
            lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) != true -> "OFF"
            last == null || System.currentTimeMillis() - last.time > 60_000 -> "WEAK"
            else -> "OK"
        }
        val bm = ctx.getSystemService(BatteryManager::class.java)
        val hb = Heartbeat(
            t = System.currentTimeMillis(), shiftId = shift.id, vehicleId = shift.vehicleId,
            lat = last?.latitude, lon = last?.longitude, bluetooth = bluetooth, gps = gps,
            batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 },
            charging = bm?.isCharging, appVersion = BuildConfig.VERSION_NAME,
            queueSize = Sync.waiting, rejected = Sync.rejected,
        )
        Session.caller(ctx).call("POST", "/heartbeat", ApiJson.encodeToString(Heartbeat.serializer(), hb))
    }
}
