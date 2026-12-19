package io.github.em07amed.drivefleet.shift

import android.content.Context
import android.location.Location
import android.util.Log
import io.github.em07amed.drivefleet.obd.Elm327
import io.github.em07amed.drivefleet.obd.FuelSource
import io.github.em07amed.drivefleet.obd.ObdLink
import io.github.em07amed.drivefleet.store.EventRow
import io.github.em07amed.drivefleet.store.FleetDb
import io.github.em07amed.drivefleet.store.GpsPointRow
import io.github.em07amed.drivefleet.store.ObdSampleRow
import io.github.em07amed.drivefleet.store.OutboxRows
import io.github.em07amed.drivefleet.store.TripRow
import io.github.em07amed.drivefleet.sync.ApiJson
import io.github.em07amed.drivefleet.sync.DtcCode
import io.github.em07amed.drivefleet.sync.DtcReport
import io.github.em07amed.drivefleet.sync.EventDto
import io.github.em07amed.drivefleet.sync.ObdDto
import io.github.em07amed.drivefleet.sync.PointDto
import io.github.em07amed.drivefleet.sync.TelemetryBatch
import io.github.em07amed.drivefleet.sync.TripEnd
import io.github.em07amed.drivefleet.sync.TripStart
import io.github.em07amed.drivefleet.trips.DriverScore
import io.github.em07amed.drivefleet.trips.Trip
import io.github.em07amed.drivefleet.trips.TripListener
import io.github.em07amed.drivefleet.trips.TripRecord
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Turns the shift's GPS fixes, OBD readings and trip events into 5-second batches, each saved with its
 * outbox request in one transaction (DRIVE-18 "How a batch is made"). Everything runs on one thread
 * of its own, so a callback from the main thread never touches the database.
 */
class FleetRecorder(
    ctx: Context,
    private val shiftId: String,
    private val vehicleId: String?,
    private val speedLimitKmh: Int?,
    private val batchSeconds: Int = 5,
    /** Called after each saved batch, to send the queue. */
    private val onSaved: () -> Unit = {},
) : TripListener {
    private val dao = FleetDb.get(ctx).dao()
    private val io: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { Thread(it, "fleet-recorder") }

    // Only touched on [io].
    private val points = ArrayList<GpsPointRow>()
    private val samples = ArrayList<ObdSampleRow>()
    private val events = ArrayList<EventRow>()
    @Volatile private var tripId: String? = null
    private var tracker = EventTracker()
    private var lastFix: Location? = null
    private var lastFixAt = 0L
    private var lastKmh: Double? = null
    private var gapOpen = false
    private var codes: Set<String> = emptySet()
    private val codesSeen = HashMap<String, Long>()
    /** The trouble code behind each FAULT event. */
    private val faultCodes = HashMap<String, String>()
    private val started = System.currentTimeMillis()

    fun start() {
        io.scheduleWithFixedDelay({ guard { sampleObd() } }, 1, 1, TimeUnit.SECONDS)
        io.scheduleWithFixedDelay({ guard { flush() } }, batchSeconds.toLong(), batchSeconds.toLong(), TimeUnit.SECONDS)
    }

    /** Saves what is left and stops. Blocks for up to a few seconds. */
    fun stop() {
        io.execute { guard { flush() } }
        io.shutdown()
        runCatching { io.awaitTermination(5, TimeUnit.SECONDS) }
    }

    val tripRunning: Boolean get() = tripId != null

    private inline fun guard(block: () -> Unit) {
        try { block() } catch (e: Exception) { Log.w(TAG, "recorder: $e") }
    }

    private fun post(block: () -> Unit) {
        if (!io.isShutdown) runCatching { io.execute { guard(block) } }
    }

    override fun onFix(l: Location, kmh: Double, at: Long) = post {
        lastFix = l
        lastFixAt = at
        lastKmh = kmh
        gapOpen = false
        points += GpsPointRow(
            shiftId = shiftId, tripId = tripId, t = at, lat = l.latitude, lon = l.longitude, kmh = kmh,
            acc = if (l.hasAccuracy()) l.accuracy.toDouble() else null,
            hdg = if (l.hasBearing()) l.bearing.toDouble() else null,
        )
        if (tripId != null) tracker.speed(at, kmh, speedLimitKmh)?.let(::add)
    }

    override fun onHarsh(braking: Boolean, at: Long, kmhPerSecond: Double) = post {
        add(Detected(if (braking) EventTracker.HARSH_BRAKE else EventTracker.HARSH_ACCEL, at, kmhPerSecond, null))
    }

    override fun onTripStarted(trip: Trip) = post {
        flush() // the points before the trip go in their own batch
        tripId = trip.id
        tracker = EventTracker()
        val row = TripRow(trip.id, shiftId, vehicleId, trip.startedAt)
        val body = ApiJson.encodeToString(TripStart.serializer(), TripStart(trip.id, shiftId, vehicleId, trip.startedAt))
        dao.saveTrip(row, OutboxRows.make("TRIP_START", "POST", "/trips", body))
    }

    override fun onTripEnded(trip: Trip) = post {
        tracker.finish().forEach(::add)
        flush()
        tripId = null
        val record = TripRecord(
            trip.startedAt, trip.endedAt, trip.meters, trip.maxKmh.roundToInt(), trip.overCount, trip.litres, 0.0,
            trip.harshBrakes, trip.harshAccels, (trip.overMs / 1000).toInt(),
        )
        val score = DriverScore.of(record)?.value ?: 100
        val method = if (trip.litres <= 0) "NONE" else when (ObdLink.latest.fuelSource) {
            FuelSource.FUEL_RATE -> "RATE"
            FuelSource.MAF -> "MAF"
            FuelSource.SPEED_DENSITY -> "SPEED_DENSITY"
            FuelSource.NONE -> "NONE"
        }
        val end = TripEnd(
            endedAt = trip.endedAt, meters = trip.meters, litres = trip.litres, fuelMethod = method,
            maxKmh = trip.maxKmh.roundToInt(), harshBrakes = trip.harshBrakes, harshAccels = trip.harshAccels,
            overSpeedCount = trip.overCount, overSpeedSeconds = (trip.overMs / 1000).toInt(),
            idleSeconds = tracker.idleSeconds, score = score,
        )
        val row = TripRow(
            trip.id, shiftId, vehicleId, trip.startedAt, trip.endedAt, trip.meters, trip.litres, method,
            end.maxKmh, end.harshBrakes, end.harshAccels, end.overSpeedCount, end.overSpeedSeconds, end.idleSeconds, score,
        )
        dao.saveTrip(row, OutboxRows.make("TRIP_END", "PATCH", "/trips/${trip.id}", ApiJson.encodeToString(TripEnd.serializer(), end)))
        onSaved()
    }

    /** One OBD summary a second, idling, fault codes and tracking gaps. */
    private fun sampleObd() {
        val now = System.currentTimeMillis()
        val r = ObdLink.latest
        val fresh = r.connected && now - r.at < 3_000
        if (fresh) {
            samples += ObdSampleRow(
                shiftId = shiftId, tripId = tripId, t = now, rpm = r.rpm, kmh = r.values[Elm327.SPEED],
                coolantC = r.coolantC, volts = r.volts, lph = r.lph, fuelPct = r.fuelPct,
            )
            if (tripId != null) tracker.engine(now, r.rpm, lastKmh)?.let(::add)
            faults(now, r.mil, r.codes)
        }
        // No GPS for a minute during a trip: the dashboard should know why the line stops.
        val since = if (lastFixAt == 0L) started else lastFixAt
        if (tripId != null && !gapOpen && now - since > 60_000) {
            gapOpen = true
            add(Detected(EventTracker.TRACKING_GAP, now, null, ((now - since) / 1000).toInt()))
        }
    }

    private fun faults(now: Long, mil: Boolean, current: List<String>) {
        val set = current.toSet()
        if (set == codes) return
        for (c in set - codes) {
            codesSeen.putIfAbsent(c, now)
            add(Detected(EventTracker.FAULT, now, null, null), c)
        }
        val report = DtcReport(
            vehicleId, now, mil,
            set.map { DtcCode(it, codesSeen[it] ?: now, now) } + (codes - set).map { DtcCode(it, codesSeen[it] ?: now, now, cleared = true) },
        )
        codes = set
        dao.insertOutbox(OutboxRows.make("DTC", "POST", "/dtcs", ApiJson.encodeToString(DtcReport.serializer(), report)))
    }

    private fun add(d: Detected, code: String? = null) {
        val l = lastFix
        events += EventRow(
            id = UUID.randomUUID().toString(), shiftId = shiftId, tripId = tripId, type = d.type, t = d.t,
            lat = l?.latitude, lon = l?.longitude, value = d.value, durationSeconds = d.durationSeconds,
        ).also { if (code != null) faultCodes[it.id] = code }
    }

    private fun flush() {
        if (points.isEmpty() && samples.isEmpty() && events.isEmpty()) return
        val batch = TelemetryBatch(
            batchId = UUID.randomUUID().toString(), shiftId = shiftId, vehicleId = vehicleId, tripId = tripId,
            points = points.map { PointDto(it.t, it.lat, it.lon, it.kmh, it.acc, it.hdg) },
            obd = samples.map { ObdDto(it.t, it.rpm, it.kmh, it.coolantC, it.volts, it.lph, it.fuelPct) },
            events = events.map { EventDto(it.id, it.type, it.t, it.lat, it.lon, it.value, it.durationSeconds, faultCodes[it.id]) },
        )
        dao.saveBatch(
            points.toList(), samples.toList(), events.toList(),
            OutboxRows.make("TELEMETRY", "POST", "/telemetry/batch", ApiJson.encodeToString(TelemetryBatch.serializer(), batch), batch.batchId),
        )
        points.clear(); samples.clear(); events.clear(); faultCodes.clear()
        onSaved()
    }

    companion object {
        private const val TAG = "FleetRecorder"
    }
}
