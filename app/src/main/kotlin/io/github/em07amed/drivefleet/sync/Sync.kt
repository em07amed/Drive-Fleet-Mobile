package io.github.em07amed.drivefleet.sync

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.em07amed.drivefleet.auth.Session
import io.github.em07amed.drivefleet.store.FleetDb
import io.github.em07amed.drivefleet.store.OutboxRow
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Sends the outbox: right away during a shift, and through WorkManager when the app is not running. */
object Sync {
    private val net = Executors.newSingleThreadExecutor { Thread(it, "fleet-sync") }
    private val busy = AtomicBoolean(false)

    /** Last round, for the shift card: requests waiting, and ones the server refused. */
    @Volatile var waiting = 0
        private set
    @Volatile var rejected = 0
        private set
    @Volatile var lastSentAt = 0L
        private set

    /** Called when the server says the driver was turned off. */
    @Volatile var onDisabled: (() -> Unit)? = null

    private fun outbox(ctx: Context): Outbox {
        val dao = FleetDb.get(ctx).dao()
        return object : Outbox {
            override fun due(limit: Int) = dao.pending(limit)
            override fun mark(row: OutboxRow, state: String, tries: Int, nextTryAt: Long, error: String?) =
                dao.mark(row.id, state, tries, nextTryAt, error)
        }
    }

    /** Sends what is due until the queue is empty or has to wait. Blocking. */
    fun drain(ctx: Context): OutboxSender.Result {
        val sender = OutboxSender(outbox(ctx), Session.caller(ctx))
        var total = OutboxSender.Result(0, 0, waiting = false)
        while (true) {
            val r = sender.sendDue()
            total = OutboxSender.Result(total.sent + r.sent, total.rejected + r.rejected, r.waiting, r.disabled)
            if (r.sent > 0) lastSentAt = System.currentTimeMillis()
            if (r.waiting || r.sent + r.rejected == 0) break
        }
        val dao = FleetDb.get(ctx).dao()
        waiting = dao.pendingCount()
        rejected = dao.rejectedCount()
        dao.cleanUp(System.currentTimeMillis())
        if (total.disabled) onDisabled?.invoke()
        return total
    }

    /** Sends in the background now, unless a send is already running. */
    fun kick(ctx: Context) {
        val app = ctx.applicationContext
        if (!Session.api.configured || !busy.compareAndSet(false, true)) return
        net.execute {
            try { drain(app) } catch (e: Exception) { Log.w("Sync", "send failed: $e") } finally { busy.set(false) }
        }
    }

    /** After the shift: WorkManager keeps trying, with the network, until the queue is empty. */
    fun later(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(androidx.work.BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("fleet-sync", ExistingWorkPolicy.REPLACE, req)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        if (!Session.api.configured) return Result.success()
        val r = Sync.drain(applicationContext)
        return if (r.disabled || FleetDb.get(applicationContext).dao().pendingCount() == 0) Result.success() else Result.retry()
    }
}
