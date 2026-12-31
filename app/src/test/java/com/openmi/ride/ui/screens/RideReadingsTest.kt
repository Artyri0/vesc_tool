package com.openmi.ride.ui.screens

import com.openmi.ride.vesc.McConfCodec
import com.openmi.ride.vesc.VescValues
import org.junit.Assert.*
import org.junit.Test

class RideReadingsTest {
    @Test fun dialUsesOneScaleForTicksAndMarker() {
        val dial = GaugeScale.speed(signed = true, peak = 0f)
        assertEquals(45f, dial.angle(-60f), 0.001f)
        assertEquals(180f, dial.angle(0f), 0.001f)
        assertEquals(270f, dial.angle(20f), 0.001f)
        assertEquals(315f, dial.angle(60f), 0.001f)
        assertEquals(listOf(-30, -20, -10, 0, 10, 20, 30), dial.marks())
        for (speed in -30 until 30) {
            assertEquals(4.5f, dial.angle(speed + 1f) - dial.angle(speed.toFloat()), 0.001f)
        }
        assertEquals(0f, dial.fraction(Float.NaN), 0f)
        assertEquals(45f, GaugeScale.battery.angle(0f), 0f)
        assertEquals(315f, GaugeScale.battery.angle(100f), 0f)
    }

    @Test fun signedAndUnsignedSpeedHaveRoomForPeakSpeed() {
        val signed = GaugeScale.speed(true, 42.3f)
        assertEquals(-50, signed.min)
        assertEquals(50, signed.max)
        assertEquals(180f, signed.angle(0f), .001f)
        val unsigned = GaugeScale.speed(false, 27f)
        assertEquals(0, unsigned.min)
        assertEquals(60, unsigned.max)
        assertEquals(180f, unsigned.angle(30f), .001f)
    }

    @Test fun centeredScalesPreserveDirection() {
        val current = GaugeScale.current(null)
        assertEquals(60f, current.angle(-60f), 0f)
        assertEquals(172.5f, current.angle(0f), 0f)
        assertEquals(285f, current.angle(60f), 0f)
        assertEquals(120f, GaugeScale.duty.angle(-100f), 0f)
        assertEquals(-105f, GaugeScale.duty.angle(100f), 0f)
        assertEquals(270f, GaugeScale.power(null, null).angle(0f), 0f)
        assertTrue(GaugeScale.consumption.angle(-8f) < GaugeScale.consumption.angle(0f))
        assertEquals(-225f, GaugeScale.temperature(100f, true).sweep, 0f)
        assertEquals(225f, GaugeScale.temperature(75f, false).sweep, 0f)
    }

    @Test fun firmwareSetsAsymmetricScalesAndNetEnergy() {
        val mc = requireNotNull(McConfCodec.decode(
            requireNotNull(javaClass.getResourceAsStream("/mcconf.bin")).use { it.readBytes() }
        ))
        val current = GaugeScale.current(mc)
        val power = GaugeScale.power(mc, 40f)
        assertEquals(-25, current.min)
        assertEquals(40, current.max)
        assertEquals(-1000, power.min)
        assertEquals(1000, power.max)
        val values = VescValues(wattHours = 18f, wattHoursCharged = 5f, distanceKm = 2f)
        assertEquals(6.5f, requireNotNull(values.averageWhKm()), 0f)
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
