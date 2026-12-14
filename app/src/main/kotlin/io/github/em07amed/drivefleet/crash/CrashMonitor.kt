package io.github.em07amed.drivefleet.crash

import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.em07amed.drivefleet.trips.LatLon

/**
 * Crash detection while the car is being read: the accelerometer and the GPS speed feed
 * [CrashLogic]; on a possible crash it asks "Are you OK?", rings, counts down a minute, and with no
 * answer shows the "Send my location" notification. Everything runs on the main thread.
 */
object CrashMonitor {
    private val logic = CrashLogic()
    private var app: Context? = null
    private var handler: Handler? = null
    private var last: LatLon? = null
    private var deadline = 0L
    private var test = false

    /** Starts listening (again, when the setting or the number changed). Does nothing until crash detection is ready. */
    fun start(ctx: Context) {
        val a = ctx.applicationContext
        app = a
        val h = handler ?: Handler(Looper.getMainLooper()).also { handler = it }
        CrashAlert.stopListening(a)
        if (CrashAlert.ready(a)) CrashAlert.listen(a, h) { g -> logic.onJolt(System.currentTimeMillis(), g) }
    }

    fun stop() {
        app?.let { CrashAlert.stopListening(it) }
    }

    /** A GPS speed (km/h) from the trip recorder. */
    fun onSpeed(now: Long, kmh: Double, at: LatLon) {
        last = at
        val a = app ?: return
        if (logic.onSpeed(now, kmh) && CrashAlert.ready(a)) begin(a, now, false)
    }

    /** A drill: the whole flow with no impact; the message says it is a test. */
    fun simulate(ctx: Context) {
        val a = ctx.applicationContext
        app = app ?: a
        val h = handler ?: Handler(Looper.getMainLooper()).also { handler = it }
        CrashAlert.refreshLocation(a)
        h.post { if (deadline == 0L) begin(a, System.currentTimeMillis(), true) }
    }

    /** "I'm OK": from the phone notification or the app. */
    fun cancel() {
        // Also covers the "no answer" stage, when the countdown is over but the alarm is still ringing.
        app?.let { CrashAlert.clear(it) }
        handler?.post {
            deadline = 0L
            test = false
        }
    }

    private fun begin(ctx: Context, now: Long, isTest: Boolean) {
        if (deadline != 0L) return
        deadline = now + CrashLogic.ANSWER_MS
        test = isTest
        CrashAlert.refreshLocation(ctx)
        CrashAlert.ask(ctx)
        tick()
    }

    private fun tick() {
        val a = app ?: return
        if (deadline == 0L) return
        if (System.currentTimeMillis() >= deadline) {
            deadline = 0L
            CrashAlert.needHelp(a, last, test)
            test = false
            return
        }
        handler?.postDelayed({ tick() }, 1_000)
    }
}
