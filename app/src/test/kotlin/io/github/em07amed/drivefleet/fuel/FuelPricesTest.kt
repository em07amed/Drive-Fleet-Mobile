package io.github.em07amed.drivefleet.fuel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelPricesTest {
    @Test fun parsesKnownGradesOnly() {
        val p = FuelPrices.parse("""{"updated":"x","92":24.5,"95":26.5,"junk":3,"80":0}""")
        assertEquals(setOf("92", "95"), p.keys)
        assertEquals(24.5, p.getValue("92"), 0.0)
    }

    @Test fun fallsBackToBuiltIn() {
        assertEquals(22.5, FuelPrices.priceOf(emptyMap(), "diesel"), 0.0)
        assertEquals(30.0, FuelPrices.priceOf(mapOf("95" to 30.0), "95"), 0.0)
        assertTrue(FuelPrices.priceOf(emptyMap(), "weird") > 0)
    }

    @Test fun fuelKindFromLicence() {
        assertEquals("petrol", FuelPrices.kindOf("بنزين"))
        assertEquals("diesel", FuelPrices.kindOf("سولار"))
        assertEquals(null, FuelPrices.kindOf(""))
        assertEquals(listOf("diesel"), FuelPrices.gradesFor("diesel"))
        assertEquals(listOf("80", "92", "95"), FuelPrices.gradesFor("petrol"))
    }
}
