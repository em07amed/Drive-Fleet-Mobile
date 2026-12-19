package io.github.em07amed.drivefleet.shift

import android.content.Context
import io.github.em07amed.drivefleet.Prefs
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.obd.ObdService
import io.github.em07amed.drivefleet.store.FleetDb
import io.github.em07amed.drivefleet.store.OutboxRows
import io.github.em07amed.drivefleet.store.ShiftRow
import io.github.em07amed.drivefleet.sync.ApiJson
import io.github.em07amed.drivefleet.sync.ShiftEnd
import io.github.em07amed.drivefleet.sync.ShiftStart
import io.github.em07amed.drivefleet.sync.Sync
import java.time.Instant
import java.util.UUID

/** Starting and ending the driver's shift: tracking runs only inside it (DRIVE-28, DRIVE-37). */
object ShiftManager {
    enum class Start { OK, NOT_SIGNED_IN, NO_CONSENT, OUTSIDE_HOURS, NO_ADAPTER }

    data class Current(val id: String, val vehicleId: Long?, val startedAt: Long)

    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences("fleet_shift", Context.MODE_PRIVATE)

    fun current(ctx: Context): Current? {
        val prefs = p(ctx)
        val id = prefs.getString("id", null) ?: return null
        return Current(id, prefs.getLong("vehicle", -1).takeIf { it >= 0 }, prefs.getLong("started", 0))
    }

    /** Whether a shift may start now; the reason when it may not. */
    fun check(ctx: Context, now: Instant = Instant.now()): Start {
        if (!Session.signedIn(ctx)) return Start.NOT_SIGNED_IN
        if (!Session.consented(ctx)) return Start.NO_CONSENT
        val cfg = Session.config(ctx)
        if (!WorkHours.isWorkTime(cfg?.shift, WorkHours.zone(cfg?.company?.timezone), now)) return Start.OUTSIDE_HOURS
        // The adapter the manager linked to the vehicle; else the one picked on this phone.
        val adapter = cfg?.vehicle?.adapterAddress ?: Prefs.obdDevice(ctx)
        if (adapter.isNullOrBlank()) return Start.NO_ADAPTER
        return Start.OK
    }

    /** Starts the shift and tracking. Call off the main thread: it writes to the database. */
    fun start(ctx: Context): Start {
        val ok = check(ctx)
        if (ok != Start.OK) return ok
        if (current(ctx) != null) { ObdService.start(ctx); return Start.OK }
        val cfg = Session.config(ctx)
        cfg?.vehicle?.adapterAddress?.let { Prefs.setObdDevice(ctx, it) }
        cfg?.vehicle?.engineLitres?.let { Prefs.setDisplacement(ctx, it) }
        val now = System.currentTimeMillis()
        val row = ShiftRow(UUID.randomUUID().toString(), cfg?.vehicle?.id, now)
        val body = ApiJson.encodeToString(ShiftStart.serializer(), ShiftStart(row.id, row.vehicleId, now))
        FleetDb.get(ctx).dao().saveShift(row, OutboxRows.make("SHIFT_START", "POST", "/shifts", body))
        p(ctx).edit().putString("id", row.id).putLong("vehicle", row.vehicleId ?: -1).putLong("started", now).apply()
        Prefs.setObdEnabled(ctx, true)
        ObdService.start(ctx)
        Sync.kick(ctx)
        return Start.OK
    }

    /**
     * Ends the shift: tracking stops, the last trip and batch are saved, then the shift end is queued
     * after them so the server gets them in order. Safe from any thread.
     */
    fun end(ctx: Context) {
        val app = ctx.applicationContext
        if (current(app) == null) { ObdService.stop(app); return }
        p(app).edit().putLong("ending", System.currentTimeMillis()).apply()
        Prefs.setObdEnabled(app, false)
        // The service closes the shift once its recorder has saved everything; with no service, close it here.
        if (ObdService.running) ObdService.stop(app) else Thread { close(app) }.start()
    }

    /** True once the driver asked to end the shift (the service is saving the last data). */
    fun ending(ctx: Context): Boolean = p(ctx).contains("ending")

    /** Writes the shift end, after the recorder stopped. Blocking. */
    fun close(ctx: Context) {
        val cur = current(ctx) ?: return
        val at = p(ctx).getLong("ending", 0).takeIf { it > 0 } ?: return
        val body = ApiJson.encodeToString(ShiftEnd.serializer(), ShiftEnd(at))
        FleetDb.get(ctx).dao().saveShift(
            ShiftRow(cur.id, cur.vehicleId, cur.startedAt, at),
            OutboxRows.make("SHIFT_END", "PATCH", "/shifts/${cur.id}", body),
        )
        p(ctx).edit().clear().apply()
        Sync.kick(ctx)
        Sync.later(ctx)
    }

    /** When the shift must stop by itself: end of work hours, or that plus the grace time while driving. */
    fun deadline(ctx: Context, startedAt: Long): Long? {
        val cfg = Session.config(ctx) ?: return null
        val hours = cfg.shift ?: return null
        return WorkHours.periodEnd(hours, WorkHours.zone(cfg.company.timezone), Instant.ofEpochMilli(startedAt))?.toEpochMilli()
    }
}
