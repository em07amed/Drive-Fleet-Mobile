package io.github.em07amed.drivefleet.store

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One work shift on this phone. */
@Entity(tableName = "shift")
data class ShiftRow(
    @PrimaryKey val id: String,
    val vehicleId: String?,
    val startedAt: Long,
    val endedAt: Long? = null,
)

/** One drive inside a shift, with its summary once it ends. */
@Entity(tableName = "trip", indices = [Index("shiftId"), Index("startedAt")])
data class TripRow(
    @PrimaryKey val id: String,
    val shiftId: String,
    val vehicleId: String?,
    val startedAt: Long,
    val endedAt: Long? = null,
    val meters: Double = 0.0,
    val litres: Double = 0.0,
    val fuelMethod: String = "NONE",
    val maxKmh: Int = 0,
    val harshBrakes: Int = 0,
    val harshAccels: Int = 0,
    val overSpeedCount: Int = 0,
    val overSpeedSeconds: Int = 0,
    val idleSeconds: Int = 0,
    val score: Int? = null,
)

@Entity(tableName = "gps_point", indices = [Index("tripId"), Index("t")])
data class GpsPointRow(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val shiftId: String,
    val tripId: String?,
    val t: Long,
    val lat: Double,
    val lon: Double,
    val kmh: Double?,
    val acc: Double?,
    val hdg: Double?,
)

@Entity(tableName = "obd_sample", indices = [Index("t")])
data class ObdSampleRow(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val shiftId: String,
    val tripId: String?,
    val t: Long,
    val rpm: Double?,
    val kmh: Double?,
    val coolantC: Double?,
    val volts: Double?,
    val lph: Double?,
    val fuelPct: Double?,
)

@Entity(tableName = "event", indices = [Index("tripId"), Index("t")])
data class EventRow(
    @PrimaryKey val id: String,
    val shiftId: String,
    val tripId: String?,
    val type: String,
    val t: Long,
    val lat: Double?,
    val lon: Double?,
    val value: Double?,
    val durationSeconds: Int?,
)

/**
 * What still has to reach the server: one ready-made request each, oldest first. [id] is the
 * batch id the server uses to drop repeats.
 */
@Entity(tableName = "outbox", indices = [Index("state", "nextTryAt")])
data class OutboxRow(
    @PrimaryKey val id: String,
    /** TELEMETRY, SHIFT_START, SHIFT_END, TRIP_START, TRIP_END, DTC, CONSENT. */
    val kind: String,
    val method: String,
    val path: String,
    val body: String,
    val createdAt: Long,
    val tries: Int = 0,
    val nextTryAt: Long = 0,
    /** PENDING, SENT or REJECTED. */
    val state: String = PENDING,
    val lastError: String? = null,
) {
    companion object {
        const val PENDING = "PENDING"
        const val SENT = "SENT"
        const val REJECTED = "REJECTED"
    }
}
