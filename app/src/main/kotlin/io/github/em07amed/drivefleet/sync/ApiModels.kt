package io.github.em07amed.drivefleet.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The Drive Fleet driver API, v1 (DRIVE-18). Field names match the contract the server is built to;
 * times are epoch milliseconds, ids made on the phone are UUID strings.
 */
val ApiJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
data class DeviceInfo(val id: String, val model: String, val os: String, val appVersion: String)

@Serializable
data class LoginRequest(val username: String, val password: String, val device: DeviceInfo)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class DriverRef(val id: Long, val name: String = "")

@Serializable
data class TokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long = 900,
    val driver: DriverRef? = null,
)

/** The server's error body: switch on the HTTP status and [message] (DRIVER_DISABLED, ACCOUNT_LOCKED, ...). */
@Serializable
data class ApiError(val status: Int = 0, val error: String = "", val message: String = "", val fieldErrors: Map<String, String> = emptyMap())

@Serializable
data class Company(
    val id: Long,
    val name: String = "",
    /** Highway limit. */
    val speedLimitKmh: Int? = null,
    /** Limit in town; not used until the app knows the road type. */
    val speedLimitCityKmh: Int? = null,
    val timezone: String = "Africa/Cairo",
)

@Serializable
data class Vehicle(
    val id: Long,
    val plate: String = "",
    /** PETROL or DIESEL. */
    val fuelType: String = "PETROL",
    val engineLitres: Double? = null,
    val adapterAddress: String? = null,
)

/** Work hours: "08:00" to "17:00" (company time) on ISO days 1 = Monday .. 7 = Sunday. */
@Serializable
data class ShiftHours(val start: String, val end: String, val days: List<Int> = (1..7).toList())

@Serializable
data class Consent(val version: String, val accepted: Boolean = false)

@Serializable
data class Tracking(val batchSeconds: Int = 5, val heartbeatSeconds: Int = 60, val tripEndStillSeconds: Int = 120)

@Serializable
data class DriverConfig(
    val driver: DriverRef,
    val company: Company,
    val vehicle: Vehicle? = null,
    val shift: ShiftHours? = null,
    val consent: Consent,
    val tracking: Tracking = Tracking(),
)

@Serializable
data class ConsentRequest(val version: String, val acceptedAt: Long)

@Serializable
data class PairRequest(val adapterAddress: String)

@Serializable
data class ShiftStart(val id: String, val vehicleId: Long?, val startedAt: Long)

@Serializable
data class ShiftEnd(val endedAt: Long)

@Serializable
data class TripStart(val id: String, val shiftId: String, val vehicleId: Long?, val startedAt: Long)

@Serializable
data class TripEnd(
    val endedAt: Long,
    val meters: Double,
    val litres: Double,
    /** RATE, MAF, SPEED_DENSITY or NONE: how the fuel was worked out. */
    val fuelMethod: String,
    val maxKmh: Int,
    val harshBrakes: Int,
    val harshAccels: Int,
    val overSpeedCount: Int,
    val overSpeedSeconds: Int,
    val idleSeconds: Int,
    val score: Int,
)

@Serializable
data class PointDto(val t: Long, val lat: Double, val lon: Double, val kmh: Double?, val acc: Double?, val hdg: Double?)

@Serializable
data class ObdDto(
    val t: Long,
    val rpm: Double? = null,
    val kmh: Double? = null,
    val coolantC: Double? = null,
    val volts: Double? = null,
    val lph: Double? = null,
    val fuelPct: Double? = null,
)

@Serializable
data class EventDto(
    val id: String,
    /** HARSH_BRAKE, HARSH_ACCEL, SPEEDING, IDLING, FAULT, TRACKING_GAP or CRASH. */
    val type: String,
    val t: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val value: Double? = null,
    val durationSeconds: Int? = null,
    /** The trouble code, on FAULT events ("P0301"). */
    val code: String? = null,
)

@Serializable
data class TelemetryBatch(
    val batchId: String,
    val shiftId: String,
    val vehicleId: Long?,
    val tripId: String?,
    val points: List<PointDto>,
    val obd: List<ObdDto>,
    val events: List<EventDto>,
)

@Serializable
data class DtcCode(val code: String, val firstSeenAt: Long, val lastSeenAt: Long, val cleared: Boolean = false)

@Serializable
data class DtcReport(val vehicleId: Long?, val t: Long, val mil: Boolean, val codes: List<DtcCode>)

@Serializable
data class Heartbeat(
    val t: Long,
    val shiftId: String?,
    val vehicleId: Long?,
    val lat: Double?,
    val lon: Double?,
    /** CONNECTED, SEARCHING, OFF or NO_PERMISSION. */
    val bluetooth: String,
    /** OK, WEAK, OFF or NO_PERMISSION. */
    val gps: String,
    val batteryPct: Int?,
    val charging: Boolean?,
    val appVersion: String,
    val queueSize: Int,
    val rejected: Int,
)
