package com.openmi.ride.vesc

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class McConfCodecTest {
    @Test
    fun roundTripRealScooterMcConf() {
        val stream = requireNotNull(javaClass.classLoader?.getResourceAsStream("mcconf.bin"))
        val raw = stream.readBytes()
        assertEquals(485, raw.size)

        val conf = McConfCodec.decode(raw)
        assertNotNull(conf)
        conf!!

        assertEquals(38.0f, conf.motorCurrentMax, 0.01f)
        assertEquals(-25.0f, conf.motorCurrentMin, 0.01f)
        assertEquals(23.0f, conf.batteryCurrentMax, 0.01f)
        assertEquals(-10.0f, conf.batteryCurrentMin, 0.01f)
        assertEquals(31.0f, conf.batteryCutStart, 0.01f)
        assertEquals(29.0f, conf.batteryCutEnd, 0.01f)
        assertEquals(65.0f, conf.tempFetStart, 0.1f)
        assertEquals(75.0f, conf.tempFetEnd, 0.1f)
        assertEquals(0.99f, conf.maxDuty, 0.001f)
        assertEquals(0.98f, conf.dutyStart, 0.001f)
        assertEquals(12.0f, conf.fwCurrentMax, 0.01f)
        assertEquals(0.92f, conf.fwDutyStart, 0.001f)
        assertEquals(listOf(255, 231, 60, 15, 147, 191, 103, 255), conf.hallTable)
        assertEquals(30, conf.motorPoles)
        assertEquals(0.241f, conf.wheelDiameterM, 0.001f)
        assertEquals(10, conf.batteryCells)
        assertEquals(12.8f, conf.batteryAh, 0.01f)

        // Round-trip encode must produce exact same 484 payload bytes!
        val encoded = McConfCodec.encodeForSetMcconf(conf)
        assertEquals(VescCommands.COMM_SET_MCCONF, encoded[0].toInt() and 0xFF)
        assertArrayEquals(raw.copyOfRange(1, raw.size), encoded.copyOfRange(1, encoded.size))
    }

    @Test
    fun vescFramingAndCrcRoundTrip() {
        val payload = byteArrayOf(0x04, 0x11, 0x22, 0x33)
        val framed = VescProtocol.pack(payload)
        var parsed: ByteArray? = null
        val parser = VescStreamParser { parsed = it }
        parser.feed(framed.copyOfRange(0, 3))
        parser.feed(framed.copyOfRange(3, framed.size))
        assertArrayEquals(payload, parsed)
    }
}
