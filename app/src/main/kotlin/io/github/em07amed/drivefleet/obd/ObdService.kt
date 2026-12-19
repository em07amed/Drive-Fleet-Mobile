package io.github.em07amed.drivefleet.obd

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.em07amed.drivefleet.crash.CrashMonitor
import io.github.em07amed.drivefleet.trips.TripRecorder
import io.github.em07amed.drivefleet.R
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.shift.FleetRecorder
import io.github.em07amed.drivefleet.shift.Heartbeats
import io.github.em07amed.drivefleet.shift.ShiftManager
import io.github.em07amed.drivefleet.shift.WorkHours
import io.github.em07amed.drivefleet.sync.Sync

/**
 * Keeps [ObdLink] connected and records drives while the driver wants it, with a notification to stop it.
 */
class ObdService : Service() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(io.github.em07amed.drivefleet.Lang.wrap(newBase))

    private var recorder: TripRecorder? = null
    private var fleet: FleetRecorder? = null
    private var timer: java.util.concurrent.ScheduledExecutorService? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        runCatching { ServiceCompat.startForeground(this, NOTE_ID, note(), type) }
            .onFailure { stopSelf(); return START_NOT_STICKY }
        running = true
        ObdLink.start(this, ObdLink.User.PHONE)
        if (recorder == null) {
            // In a shift, every fix, reading and event also goes to the fleet recorder and on to the server.
            val shift = ShiftManager.current(this)?.takeIf { !ShiftManager.ending(this) }
            val cfg = Session.config(this)
            val app = applicationContext
            fleet = shift?.let {
                FleetRecorder(
                    app, it.id, it.vehicleId, cfg?.company?.speedLimitKmh, cfg?.tracking?.batchSeconds ?: 5,
                    onSaved = { Sync.kick(app) },
                ).also { f -> f.start() }
            }
            recorder = TripRecorder(
                this, fleet, cfg?.company?.speedLimitKmh?.takeIf { shift != null },
                (cfg?.tracking?.tripEndStillSeconds ?: 120) * 1000L,
            ).also { it.start() }
            if (shift != null) startShiftTimer(shift, cfg?.tracking?.heartbeatSeconds ?: 60)
        }
        CrashMonitor.start(this)
        return START_STICKY
    }

    /** Heartbeat every minute, and the shift's own end at the end of work hours. */
    private fun startShiftTimer(shift: ShiftManager.Current, heartbeatSeconds: Int) {
        val app = applicationContext
        val deadline = ShiftManager.deadline(app, shift.startedAt)
        Sync.onDisabled = {
            // The manager turned this driver off: stop, and the app shows sign-in.
            ShiftManager.end(app)
        }
        timer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor().also { t ->
            t.scheduleWithFixedDelay({
                runCatching {
                    Heartbeats.send(app, shift)
                    val now = System.currentTimeMillis()
                    val driving = recorder?.driving == true
                    if (deadline != null && now >= deadline && (!driving || now >= deadline + WorkHours.GRACE_MS)) {
                        ShiftManager.end(app)
                    }
                    if (Session.configAge(app) > 6 * 3_600_000L) Session.refreshConfig(app)
                }
            }, 2, heartbeatSeconds.toLong().coerceAtLeast(15), java.util.concurrent.TimeUnit.SECONDS)
        }
    }

    override fun onDestroy() {
        running = false
        timer?.shutdownNow()
        timer = null
        recorder?.stop()
        CrashMonitor.stop()
        recorder = null
        ObdLink.stop(ObdLink.User.PHONE)
        val f = fleet
        fleet = null
        val app = applicationContext
        // Save the last batch, then close the shift if the driver ended it; off the main thread.
        Thread {
            f?.stop()
            ShiftManager.close(app)
        }.start()
        super.onDestroy()
    }

    private fun note(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.obd_phone_channel), NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, ObdActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ObdService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_car)
            .setContentTitle(getString(R.string.obd_phone_note_title))
            .setContentText(getString(R.string.obd_phone_note_text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.obd_phone_stop), stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "obd_phone"
        private const val NOTE_ID = 4207
        private const val ACTION_STOP = "io.github.em07amed.drivefleet.obd.STOP"

        /** Whether OBD is on. */
        @Volatile var running = false
            private set

        fun start(ctx: Context) = ContextCompat.startForegroundService(ctx, Intent(ctx, ObdService::class.java))

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, ObdService::class.java)) }
    }
}
