package io.github.em07amed.drivefleet.crash

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.net.Uri
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import androidx.core.app.NotificationCompat
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.trips.LatLon
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sqrt

/**
 * The Android side of crash detection (off until the driver turns it on and gives a
 * number): the accelerometer while driving, the "are you OK?" notification, and, when
 * nobody answers in time, a notification that opens a ready message with the car's location
 * (and a dial button). Sending an SMS by itself needs SEND_SMS, which makes Play Protect block
 * the app, so the message is one tap away instead. [CrashLogic] decides.
 */
object CrashAlert {
    private const val CHANNEL_ID = "crash"
    private const val NOTIFICATION_ID = 4720
    const val ACTION_OK = "io.github.em07amed.drivefleet.CRASH_OK"

    private var listener: SensorEventListener? = null

    fun ready(ctx: Context): Boolean =
        Prefs.crashDetect(ctx) && !Prefs.crashContact(ctx).isNullOrBlank()

    /** Jolts in g (gravity removed) go to [onJolt] on [handler]'s thread. */
    fun listen(ctx: Context, handler: Handler, onJolt: (Double) -> Unit) {
        stopListening(ctx)
        val sm = ctx.getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: return
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
                onJolt(sqrt((x * x + y * y + z * z).toDouble()) / SensorManager.GRAVITY_EARTH)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_GAME, handler)
        listener = l
    }

    fun stopListening(ctx: Context) {
        val l = listener ?: return
        ctx.getSystemService(SensorManager::class.java)?.unregisterListener(l)
        listener = null
    }

    private fun channel(ctx: Context): NotificationManager? {
        val m = ctx.getSystemService(NotificationManager::class.java) ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            m.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_channel), NotificationManager.IMPORTANCE_HIGH),
            )
        }
        return m
    }

    // The alarm: on the alarm stream, so it is heard even with the phone on silent or vibrate.
    private var ringing: android.media.Ringtone? = null
    private val stopper = android.os.Handler(android.os.Looper.getMainLooper())

    private fun alarm(ctx: Context, forMs: Long) {
        silence(ctx)
        runCatching {
            val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(ctx, android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
            ringing = android.media.RingtoneManager.getRingtone(ctx, uri)?.apply {
                audioAttributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
        }
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION") ctx.getSystemService(android.os.Vibrator::class.java)
            }
            v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 1))
        }
        stopper.postDelayed({ silence(ctx) }, forMs)
    }

    private fun silence(ctx: Context) {
        stopper.removeCallbacksAndMessages(null)
        runCatching { ringing?.stop() }
        ringing = null
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator?.cancel()
            } else {
                @Suppress("DEPRECATION") ctx.getSystemService(android.os.Vibrator::class.java)?.cancel()
            }
        }
    }

    /** The "I'm OK" button: sent straight to [CrashOkReceiver] (the manifest receiver has no intent filter, so an implicit action never reached it). */
    private fun okIntent(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, CrashOkReceiver::class.java).setAction(ACTION_OK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** "Are you OK?" on the phone, with an "I'm OK" button, and an alarm until it is answered. */
    fun ask(context: Context) {
        val ctx = context
        alarm(context.applicationContext, CrashLogic.ANSWER_MS)
        val m = channel(ctx) ?: return
        val ok = okIntent(ctx)
        m.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_car)
                .setContentTitle(io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_ask_title))
                .setContentText(io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_ask_text, Prefs.crashContact(ctx).orEmpty()))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOngoing(true)
                .addAction(0, io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_ok), ok)
                .setContentIntent(ok)
                .build(),
        )
    }

    fun clear(ctx: Context) {
        silence(ctx.applicationContext)
        ctx.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
    }

    /** The message text: where the car is and when. */
    /** A fix asked of the phone by [refreshLocation]; used when the drive gave none. */
    @Volatile private var fresh: LatLon? = null

    private fun canLocate(ctx: Context) =
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Asks the phone for a fresh position now, so it is ready when the message is written. */
    @android.annotation.SuppressLint("MissingPermission")
    fun refreshLocation(ctx: Context) {
        if (!canLocate(ctx)) return
        val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && lm.hasProvider(android.location.LocationManager.FUSED_PROVIDER)) add(android.location.LocationManager.FUSED_PROVIDER)
            add(android.location.LocationManager.GPS_PROVIDER)
            add(android.location.LocationManager.NETWORK_PROVIDER)
        }.filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        for (p in providers) {
            runCatching {
                lm.getCurrentLocation(p, null, ctx.mainExecutor) { l -> if (l != null) fresh = LatLon(l.latitude, l.longitude) }
            }
        }
    }

    /** The phone's own idea of where it is: a fresh fix, else the newest one any provider remembers. */
    @android.annotation.SuppressLint("MissingPermission")
    fun phoneLocation(ctx: Context): LatLon? {
        fresh?.let { return it }
        if (!canLocate(ctx)) return null
        val lm = ctx.getSystemService(android.location.LocationManager::class.java) ?: return null
        return runCatching { lm.allProviders.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time } }
            .getOrNull()?.let { LatLon(it.latitude, it.longitude) }
    }

    fun message(context: Context, at: LatLon?, test: Boolean): String {
        val ctx = context
        val time = SimpleDateFormat("h:mm a", Locale.US).format(Date())
        val where = (at ?: phoneLocation(ctx))?.let { String.format(Locale.US, "https://maps.google.com/?q=%.5f,%.5f", it.lat, it.lon) }
            ?: io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_sms_no_location)
        return io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(if (test) R.string.crash_sms_test else R.string.crash_sms, time, where)
    }

    /** The messaging app, open on the chosen number with the message written; null without a number. */
    fun composeIntent(ctx: Context, at: LatLon?, test: Boolean): Intent? {
        val number = Prefs.crashContact(ctx)?.takeIf { it.isNotBlank() } ?: return null
        return Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
            .putExtra("sms_body", message(ctx, at, test))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** No answer: "Send my location" (opens the ready message) and "Call" on the phone. */
    fun needHelp(context: Context, at: LatLon?, test: Boolean = false) {
        val ctx = context
        // No answer: ring again for a while, so someone nearby hears it too.
        alarm(context.applicationContext, 30_000)
        val m = channel(ctx) ?: return
        val send = composeIntent(ctx, at, test) ?: return
        val number = Prefs.crashContact(ctx).orEmpty()
        val sendPi = PendingIntent.getActivity(ctx, 1, send, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val callPi = PendingIntent.getActivity(
            ctx, 2,
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        m.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_car)
                .setContentTitle(io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_help_title))
                .setContentText(io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_help_text, number))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(sendPi)
                .addAction(0, io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_help_send), sendPi)
                .addAction(0, io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_help_call), callPi)
                .addAction(0, io.github.em07amed.drivefleet.Lang.wrap(ctx.applicationContext).getString(R.string.crash_ok), okIntent(ctx))
                .setAutoCancel(true)
                .build(),
        )
    }
}

/** The "I'm OK" button on the phone notification. */
class CrashOkReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == CrashAlert.ACTION_OK) {
            // Stop the alarm and the notification at once, whatever stage the alert is in, then end the countdown.
            CrashAlert.clear(context)
            CrashMonitor.cancel()
        }
    }
}
