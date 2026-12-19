package io.github.em07amed.drivefleet.store

import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/** Builds outbox rows with a creation time that never repeats, so the queue keeps its order. */
object OutboxRows {
    private val last = AtomicLong(0)

    private fun stamp(): Long {
        val now = System.currentTimeMillis()
        return last.updateAndGet { prev -> if (now > prev) now else prev + 1 }
    }

    fun make(kind: String, method: String, path: String, body: String, id: String = UUID.randomUUID().toString()) =
        OutboxRow(id = id, kind = kind, method = method, path = path, body = body, createdAt = stamp())
}
