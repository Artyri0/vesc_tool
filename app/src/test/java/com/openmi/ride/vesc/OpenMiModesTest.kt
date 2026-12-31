package com.openmi.ride.vesc

import org.junit.Assert.*
import org.junit.Test

class OpenMiModesTest {
    private val reply = "Modes: 1(ECO)=16 kmh 13A, 2(D)=25 kmh 20A, 3(S)=1337 kmh 28A, Kick=3 kmh, Cruise=2, Delay=1, Beep=0"

    @Test fun readsAllGroupsIncludingDisabledBeep() {
        assertEquals(OpenMiSettings(cruiseBeep = false), OpenMiModes.parse(reply))
    }

    @Test fun rejectsPercentPartialAndMalformedSnapshots() {
        for (invalid in listOf(reply.replace("20A", "20%"), reply.substringBefore(", Kick"),
            reply.replace("1337", "99999999999999"), reply.replace("Beep=0", "Beep=2"),
            reply.substringBefore(", Beep"))) {
            assertNull(OpenMiModes.parse(invalid))
        }
    }

    @Test fun writesOnlyChangedGroups() {
        val modes = requireNotNull(OpenMiModes.parse(reply))
        assertTrue(OpenMiModes.changes(modes, modes).isEmpty())
        assertEquals(listOf("mode 2 23 20"), OpenMiModes.changes(modes, modes.copy(driveKmh = 23)))
        assertEquals(listOf("mode 1 16 12", "mode 3 30 25", "kick 2", "cruise 2 1 1"),
            OpenMiModes.changes(modes, modes.copy(ecoAmp = 12, sportAmp = 25, sportKmh = 30,
                kickstartKmh = 2, cruiseBeep = true)))
    }
}
