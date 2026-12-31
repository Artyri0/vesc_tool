package com.openmi.ride.ui.screens

import com.openmi.ride.vesc.AppConfCodec
import com.openmi.ride.vesc.McConfCodec
import com.openmi.ride.vesc.OpenMiSettings
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class ParametersTest {
    @Test fun editAllowsSignedValuesAndDecimalCommaWithoutClampingInvalidInput() {
        val control = NumberControl("A", .5f, 2, -65f..-5f)
        assertEquals(-12.25f, requireNotNull(control.parse("-12,25")), 0f)
        for (value in listOf("-", "", "1e4", "NaN", "-66", "-2", "-7.125", "-6,1.0")) {
            assertNull(value, control.parse(value))
        }
    }

    @Test fun threeModeRowsEditAllSixValuesIndependently() {
        val page = openmiPages.single()
        assertEquals(3, page.modes.size)
        assertTrue(page.modes.all { it.speed !in page.fields && it.current !in page.fields })
        val baseline = OpenMiSettings(kickstartKmh = 4, cruiseBeep = false)
        var draft = baseline
        for ((i, row) in page.modes.withIndex()) {
            val initialAmps = row.current.read(draft)
            draft = row.speed.edit(draft, 17f + i)
            assertEquals(initialAmps, row.current.read(draft), 0f)
            draft = row.current.edit(draft, 12f + i)
            assertEquals(17f + i, row.speed.read(draft), 0f)
        }
        assertEquals(baseline.copy(ecoKmh = 17, ecoAmp = 12, driveKmh = 18,
            driveAmp = 13, sportKmh = 19, sportAmp = 14), draft)
        val sport = page.modes.last()
        assertEquals(draft.copy(sportKmh = 1337), sport.speed.edit(draft, sport.speed.read(baseline)))
    }

    @Test fun hallEditChangesOnlySelectedRawByte() {
        val bytes = requireNotNull(javaClass.getResourceAsStream("/mcconf.bin")).use { it.readBytes() }
        val mc = requireNotNull(McConfCodec.decode(bytes))
        val halls = motorPages[4].fields
        assertEquals(8, halls.size)
        for (i in halls.indices) {
            assertEquals(mc.hallTable[i].toFloat(), halls[i].read(mc), 0f)
            val edited = halls[i].edit(mc, 111f)
            val expected = bytes.copyOfRange(1, bytes.size)
            expected[237 + i] = 111
            val encoded = McConfCodec.encodeForSetMcconf(edited)
            assertArrayEquals(expected, encoded.copyOfRange(1, encoded.size))
        }
    }

    @Test fun adcChoiceAndCenterAreInSmartEscLayout() {
        val raw = ByteArray(476)
        ByteBuffer.wrap(raw).putInt(AppConfCodec.EXPECTED_SIGNATURE.toInt()).putInt(5, 1000)
            .put(29, 5).put(86, 8).putFloat(99, 1.75f).put(111, 1).put(112, 1).put(450, 99)
        val cfg = requireNotNull(AppConfCodec.decode(raw))
        assertEquals(8, cfg.adcCtrlType)
        assertEquals(1.75f, cfg.adcVoltageCenter, 0f)
        val encoded = AppConfCodec.encodeForSetAppconf(cfg)
        assertArrayEquals(raw, encoded.copyOfRange(1, encoded.size))
        val fields = appPages[1].fields
        val edited = fields[3].edit(fields.first().edit(cfg, 14f), 1.5f)
        val expected = raw.copyOf()
        ByteBuffer.wrap(expected).put(86, 14).putFloat(99, 1.5f)
        val result = AppConfCodec.encodeForSetAppconf(edited)
        assertArrayEquals(expected, result.copyOfRange(1, result.size))
    }
}
