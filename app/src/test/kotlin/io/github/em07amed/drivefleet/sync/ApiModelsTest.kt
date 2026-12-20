package io.github.em07amed.drivefleet.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The JSON shape matches the driver API contract (driver-api-v1). */
class ApiModelsTest {
    @Test fun readsConfig() {
        val json = """
            {"driver":{"id":17,"name":"Ali"},
             "company":{"id":3,"name":"Acme","speedLimitKmh":90,"speedLimitCityKmh":60,"timezone":"Africa/Cairo"},
             "vehicle":{"id":42,"plate":"ABC 123","fuelType":"DIESEL","engineLitres":2.5,"adapterAddress":"00:1D:A5:68:98:8B"},
             "shift":{"start":"08:00","end":"17:00","days":[6,7,1,2,3,4]},
             "consent":{"version":"2026-12-19","accepted":false},
             "tracking":{"batchSeconds":5,"heartbeatSeconds":60,"tripEndStillSeconds":120},
             "somethingNew":1}
        """.trimIndent()
        val c = ApiJson.decodeFromString(DriverConfig.serializer(), json)
        assertEquals("DIESEL", c.vehicle?.fuelType)
        assertEquals(90, c.company.speedLimitKmh)
        assertEquals(42L, c.vehicle?.id)
        assertEquals(listOf(6, 7, 1, 2, 3, 4), c.shift?.days)
        assertFalse(c.consent.accepted)
    }

    @Test fun configWithoutVehicleOrShift() {
        val c = ApiJson.decodeFromString(
            DriverConfig.serializer(),
            """{"driver":{"id":1},"company":{"id":2},"vehicle":null,"consent":{"version":"1"}}""",
        )
        assertNull(c.vehicle)
        assertNull(c.shift)
        assertEquals(5, c.tracking.batchSeconds)
    }

    @Test fun writesTelemetryBatch() {
        val b = TelemetryBatch(
            "b1", "s1", 42L, "t1",
            listOf(PointDto(1000, 30.04, 31.23, 42.0, 6.0, null)),
            listOf(ObdDto(1000, rpm = 1800.0)),
            listOf(EventDto("e1", "FAULT", 1000, code = "P0301")),
        )
        val s = ApiJson.encodeToString(TelemetryBatch.serializer(), b)
        assertTrue(s.startsWith("{\"batchId\":\"b1\",\"shiftId\":\"s1\",\"vehicleId\":42,\"tripId\":\"t1\""))
        assertTrue(s.contains("\"points\":[{\"t\":1000,\"lat\":30.04,\"lon\":31.23,\"kmh\":42.0,\"acc\":6.0}]"))
        assertTrue(s.contains("\"obd\":[{\"t\":1000,\"rpm\":1800.0}]"))
        assertTrue(s.contains("\"code\":\"P0301\""))
    }
}
