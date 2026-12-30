package com.openmi.ride.ui.screens

import com.openmi.ride.vesc.McConfCodec
import com.openmi.ride.vesc.VescValues
import org.junit.Assert.*
import org.junit.Test

class RideReadingsTest {
    @Test fun dialUsesOneScaleForTicksAndMarker() {
        assertEquals(150f, SpeedScale.angle(-1f), 0.001f)
        assertEquals(270f, SpeedScale.angle(30f), 0.001f)
        assertEquals(390f, SpeedScale.angle(100f), 0.001f)
        for (speed in 0 until 60) {
            assertEquals(4f, SpeedScale.angle(speed + 1f) - SpeedScale.angle(speed.toFloat()), 0.001f)
        }
        assertEquals(0f, SpeedScale.fraction(Float.NaN), 0f)
    }

    @Test fun centeredScalesPreserveDirection() {
        assertEquals(-0.5f, signedLevel(-30f, 60f), 0f)
        assertEquals(0f, signedLevel(0f, 100f), 0f)
        assertEquals(1f, signedLevel(1700f, 1500f), 0f)
        assertEquals(-1f, signedLevel(-1700f, 1500f), 0f)
    }

    @Test fun consumptionRequiresMotionAndRetainsRegen() {
        val v = VescValues(currentIn = -4f, vIn = 40f, wattHours = 22f)
        assertNull(v.instantWhKm())
        assertNull(v.averageWhKm())
        assertEquals(-8f, requireNotNull(v.copy(speedKmh = 20f).instantWhKm()), 0f)
        assertEquals(11f, requireNotNull(v.copy(distanceKm = 2f).averageWhKm()), 0f)
    }

    @Test fun rangeRequiresConsumptionAndUsesConfiguredCapacity() {
        val mc = requireNotNull(McConfCodec.decode(
            requireNotNull(javaClass.getResourceAsStream("/mcconf.bin")).use { it.readBytes() }
        ))
        assertNull(estimateRange(90f, null, mc))
        assertNull(estimateRange(90f, 0f, mc))
        assertNull(estimateRange(null, 15f, mc))
        assertEquals(0f, requireNotNull(estimateRange(0f, 12f, mc)), 0f)
        assertEquals(19.2f, requireNotNull(estimateRange(50f, 12f, mc)), 0.001f)
        assertEquals(10f, requireNotNull(estimateRange(50f, 14f, null)), 0.001f)
    }

    @Test fun tripStartsAtFirstSampleAndSurvivesCounterReset() {
        val trip = TripCounter()
        assertEquals(0f, trip.record(312f), 0f)
        assertEquals(2.5f, trip.record(314.5f), 0f)
        assertEquals(2.5f, trip.record(0f), 0f)
        assertEquals(3f, trip.record(0.5f), 0f)
    }
}
