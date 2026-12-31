package com.openmi.ride.vesc

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class SmartEscReadingsTest {
    @Test fun setupUsesUnsignedControllerCountersAndRejectsPartialPackets() {
        val packet = ByteBuffer.allocate(70)
            .put(0, 47).putInt(58, 137250).putInt(62, 43210).putInt(66, -1).array()
        val data = requireNotNull(VescProtocol.parseSetup(packet))
        assertEquals(137.25f, data.remainingWh, .001f)
        assertEquals(43210L, data.odometerMeters)
        assertEquals(4294967295L, data.uptimeMs)
        assertNull(VescProtocol.parseSetup(packet.copyOf(69)))
        assertNull(VescProtocol.parseSetup(packet.copyOf(71)))
        packet[0] = 50
        assertNull(VescProtocol.parseSetup(packet))
    }

    @Test fun reportedModeIgnoresStatusFlagsAndPreservesEmptyBattery() {
        for ((bits, mode) in mapOf(0 to 0, 1 to 2, 2 to 1, 4 to 3, 3 to 0)) {
            val pl = byteArrayOf(201.toByte(), (bits or 0x80).toByte(), 0, 0, 0, 0, 0, 0)
            val result = requireNotNull(VescProtocol.parseDashState(pl))
            assertEquals(mode, result.mode)
            assertEquals(0, result.batteryPct)
        }
    }

    @Test fun tenCellSmartEscPacketUsesMilliampHoursAndMilliwattHours() {
        val buf = ByteBuffer.allocate(71).put(96)
            .putInt(36_500_000).putInt(36_500_000).putInt(-2_000_000).putInt(-2_000_000)
            .putInt(1_250).putInt(45_625).put(10)
        repeat(10) { buf.putShort((3600 + it).toShort()) }
        repeat(10) { buf.put(0) }
        buf.put(1).putShort(2150).putShort(2380).putShort(0).putShort(0)
            .putShort(2380).putShort(0).putShort(1000)
        val bms = requireNotNull(VescProtocol.parseBmsValues(buf.array()))
        assertEquals(10, bms.cellsMv.size)
        assertEquals(9, bms.spreadMv)
        assertEquals(1.25f, bms.ahCnt, 0f)
        assertEquals(45.625f, bms.whCnt, 0f)
        assertEquals(-73f, bms.powerW, .001f)
        assertEquals(23.8f, bms.temp2C, .001f)
        assertEquals(0f, bms.socPct, .001f)
    }
}
