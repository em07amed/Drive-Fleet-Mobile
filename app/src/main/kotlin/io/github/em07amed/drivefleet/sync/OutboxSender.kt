package io.github.em07amed.drivefleet.sync

import io.github.em07amed.drivefleet.store.OutboxRow

/** The send queue as the sender sees it, so it can be faked in tests. */
interface Outbox {
    fun due(limit: Int): List<OutboxRow>
    fun mark(row: OutboxRow, state: String, tries: Int, nextTryAt: Long, error: String?)
}

/** Calls the server with a fresh access token; refreshes it once on a 401. */
interface AuthedCaller {
    fun call(method: String, path: String, json: String?): Outcome
}

/**
 * Sends the outbox oldest first, up to [batch] requests a round. It stops at the first request that has
 * to wait, so a trip's batches always reach the server in order.
 */
class OutboxSender(
    private val outbox: Outbox,
    private val api: AuthedCaller,
    private val clock: () -> Long = System::currentTimeMillis,
    private val batch: Int = 20,
) {
    data class Result(val sent: Int, val rejected: Int, val waiting: Boolean, val disabled: Boolean = false)

    fun sendDue(): Result {
        var sent = 0
        var rejected = 0
        val now = clock()
        for (row in outbox.due(batch)) {
            if (row.nextTryAt > now) return Result(sent, rejected, waiting = true)
            when (val o = api.call(row.method, row.path, row.body)) {
                is Outcome.Sent -> { outbox.mark(row, OutboxRow.SENT, row.tries + 1, 0, null); sent++ }
                is Outcome.Rejected -> { outbox.mark(row, OutboxRow.REJECTED, row.tries + 1, 0, "${o.code} ${o.error}"); rejected++ }
                is Outcome.Disabled -> return Result(sent, rejected, waiting = true, disabled = true)
                is Outcome.Unauthorized, is Outcome.RetryLater -> {
                    val tries = row.tries + 1
                    val why = if (o is Outcome.RetryLater) o.reason else "unauthorized"
                    outbox.mark(row, OutboxRow.PENDING, tries, now + Retry.delayMs(tries), why)
                    return Result(sent, rejected, waiting = true)
                }
            }
        }
        return Result(sent, rejected, waiting = false)
    }
}
