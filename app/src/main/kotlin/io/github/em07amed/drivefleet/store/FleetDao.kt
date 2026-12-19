package io.github.em07amed.drivefleet.store

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Dao
interface FleetDao {
    @Upsert fun upsertShift(s: ShiftRow)
    @Query("SELECT * FROM shift WHERE id = :id") fun shift(id: String): ShiftRow?

    @Upsert fun upsertTrip(t: TripRow)
    @Query("SELECT * FROM trip WHERE id = :id") fun trip(id: String): TripRow?
    @Query("SELECT * FROM trip WHERE startedAt >= :since ORDER BY startedAt DESC") fun tripsSince(since: Long): List<TripRow>

    @Insert fun insertPoints(p: List<GpsPointRow>)
    @Insert fun insertSamples(s: List<ObdSampleRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertEvents(e: List<EventRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun insertOutbox(o: OutboxRow)

    /** One 5-second batch: the rows and the request that sends them, together or not at all. */
    @Transaction
    fun saveBatch(points: List<GpsPointRow>, samples: List<ObdSampleRow>, events: List<EventRow>, out: OutboxRow) {
        if (points.isNotEmpty()) insertPoints(points)
        if (samples.isNotEmpty()) insertSamples(samples)
        if (events.isNotEmpty()) insertEvents(events)
        insertOutbox(out)
    }

    @Transaction
    fun saveTrip(t: TripRow, out: OutboxRow) {
        upsertTrip(t)
        insertOutbox(out)
    }

    @Transaction
    fun saveShift(s: ShiftRow, out: OutboxRow) {
        upsertShift(s)
        insertOutbox(out)
    }

    // The send queue.
    @Query("SELECT * FROM outbox WHERE state = 'PENDING' ORDER BY createdAt LIMIT :limit")
    fun pending(limit: Int): List<OutboxRow>
    @Query("SELECT COUNT(*) FROM outbox WHERE state = 'PENDING'") fun pendingCount(): Int
    @Query("SELECT COUNT(*) FROM outbox WHERE state = 'REJECTED'") fun rejectedCount(): Int
    @Query("UPDATE outbox SET state = :state, tries = :tries, nextTryAt = :nextTryAt, lastError = :error WHERE id = :id")
    fun mark(id: String, state: String, tries: Int, nextTryAt: Long, error: String?)

    // Clean-up: sent requests go at once, raw points and samples a week after, the rest after 30 days.
    @Query("DELETE FROM outbox WHERE state = 'SENT'") fun dropSent()
    @Query("DELETE FROM outbox WHERE state = 'REJECTED' AND createdAt < :before") fun dropRejected(before: Long)
    @Query("DELETE FROM gps_point WHERE t < :before") fun dropPoints(before: Long)
    @Query("DELETE FROM obd_sample WHERE t < :before") fun dropSamples(before: Long)
    @Query("DELETE FROM event WHERE t < :before") fun dropEvents(before: Long)
    @Query("DELETE FROM trip WHERE startedAt < :before") fun dropTrips(before: Long)
    @Query("DELETE FROM shift WHERE startedAt < :before") fun dropShifts(before: Long)

    @Transaction
    fun cleanUp(now: Long) {
        val day = 86_400_000L
        dropSent()
        dropRejected(now - 30 * day)
        // Raw data stays while it is still waiting to be sent (it lives in the outbox body, so the rows can go).
        dropPoints(now - 7 * day)
        dropSamples(now - 7 * day)
        dropEvents(now - 30 * day)
        dropTrips(now - 30 * day)
        dropShifts(now - 30 * day)
    }
}
