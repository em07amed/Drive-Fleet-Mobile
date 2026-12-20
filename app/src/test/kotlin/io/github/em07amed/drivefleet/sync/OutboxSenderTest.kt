package io.github.em07amed.drivefleet.sync

import io.github.em07amed.drivefleet.store.OutboxRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxSenderTest {
    private class FakeOutbox(rows: List<OutboxRow>) : Outbox {
        val rows = rows.toMutableList()
        override fun due(limit: Int) = rows.filter { it.state == OutboxRow.PENDING }.sortedBy { it.createdAt }.take(limit)
        override fun mark(row: OutboxRow, state: String, tries: Int, nextTryAt: Long, error: String?) {
            val i = rows.indexOfFirst { it.id == row.id }
            rows[i] = row.copy(state = state, tries = tries, nextTryAt = nextTryAt, lastError = error)
        }
        fun state(id: String) = rows.first { it.id == id }
    }

    private class FakeApi(vararg answers: Outcome) : AuthedCaller {
        val queue = ArrayDeque(answers.toList())
        val calls = mutableListOf<String>()
        override fun call(method: String, path: String, json: String?): Outcome {
            calls += "$method $path"
            return queue.removeFirstOrNull() ?: Outcome.Sent("{}")
        }
    }

    private fun row(id: String, at: Long) = OutboxRow(id, "TELEMETRY", "POST", "/telemetry/batch", "{}", createdAt = at)

    @Test fun sendsOldestFirstAndCountsDuplicatesAsSent() {
        val box = FakeOutbox(listOf(row("b", 2), row("a", 1)))
        val api = FakeApi(Outcome.Sent("{\"duplicate\":true}", duplicate = true), Outcome.Sent("{}"))
        val r = OutboxSender(box, api, clock = { 100 }).sendDue()
        assertEquals(2, r.sent)
        assertFalse(r.waiting)
        assertEquals(OutboxRow.SENT, box.state("a").state)
        assertEquals(OutboxRow.SENT, box.state("b").state)
    }

    @Test fun stopsAtTheFirstFailureSoOrderIsKept() {
        val box = FakeOutbox(listOf(row("a", 1), row("b", 2)))
        val api = FakeApi(Outcome.RetryLater("offline"))
        val r = OutboxSender(box, api, clock = { 1_000 }).sendDue()
        assertTrue(r.waiting)
        assertEquals(1, api.calls.size)
        val a = box.state("a")
        assertEquals(OutboxRow.PENDING, a.state)
        assertEquals(1, a.tries)
        assertEquals(1_000 + 5_000L, a.nextTryAt)
        assertEquals(OutboxRow.PENDING, box.state("b").state)
    }

    @Test fun waitsUntilTheNextTryTime() {
        val box = FakeOutbox(listOf(row("a", 1).copy(tries = 2, nextTryAt = 50_000)))
        val api = FakeApi()
        val r = OutboxSender(box, api, clock = { 10_000 }).sendDue()
        assertTrue(r.waiting)
        assertTrue(api.calls.isEmpty())
    }

    @Test fun parksRejectedRequestsAndCarriesOn() {
        val box = FakeOutbox(listOf(row("a", 1), row("b", 2)))
        val api = FakeApi(Outcome.Rejected(422, "OUTSIDE_SHIFT"), Outcome.Sent("{}"))
        val r = OutboxSender(box, api, clock = { 1 }).sendDue()
        assertEquals(1, r.sent)
        assertEquals(1, r.rejected)
        assertEquals(OutboxRow.REJECTED, box.state("a").state)
        assertEquals("422 OUTSIDE_SHIFT", box.state("a").lastError)
        assertEquals(OutboxRow.SENT, box.state("b").state)
    }

    @Test fun disabledDriverStopsSending() {
        val box = FakeOutbox(listOf(row("a", 1)))
        val r = OutboxSender(box, FakeApi(Outcome.Disabled), clock = { 1 }).sendDue()
        assertTrue(r.disabled)
        assertEquals(OutboxRow.PENDING, box.state("a").state)
    }

    @Test fun anHourOfflineThenCatchesUpWithNoneLostOrDoubled() {
        // 720 batches made while offline (5 s apart for an hour), then the network comes back.
        val box = FakeOutbox((1..720).map { row("b$it", it.toLong()) })
        var online = false
        val sent = mutableListOf<String>()
        val api = object : AuthedCaller {
            override fun call(method: String, path: String, json: String?): Outcome = if (online) Outcome.Sent("{}") else Outcome.RetryLater("offline")
        }
        var now = 0L
        val sender = OutboxSender(box, api, clock = { now })
        repeat(20) { sender.sendDue(); now += 300_000 }
        online = true
        now += 300_000
        var rounds = 0
        while (box.due(1).isNotEmpty() && rounds < 100) {
            val before = box.rows.filter { it.state == OutboxRow.SENT }.map { it.id }.toSet()
            sender.sendDue()
            sent += box.rows.filter { it.state == OutboxRow.SENT && it.id !in before }.map { it.id }
            rounds++
        }
        assertEquals(720, sent.size)
        assertEquals(720, sent.toSet().size)
        assertEquals((1..720).map { "b$it" }, sent)
    }
}
