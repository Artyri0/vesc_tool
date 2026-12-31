package com.openmi.ride.vesc

/** SmartESC terminal.c prints one complete, amp-based snapshot for the "mode" command. */
internal object OpenMiModes {
    private val reply = Regex(
        """Modes:\s*1\(ECO\)=(\d+)\s*kmh\s*(\d+)A,\s*2\(D\)=(\d+)\s*kmh\s*(\d+)A,\s*""" +
            """3\(S\)=(\d+)\s*kmh\s*(\d+)A,\s*Kick=(\d+)\s*kmh,\s*Cruise=([012]),\s*Delay=(\d+),\s*Beep=([01])"""
    )

    fun parse(text: String): OpenMiSettings? {
        val match = reply.matchEntire(text.trim()) ?: return null
        val n = match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
        return OpenMiSettings(
            ecoKmh = n[0], ecoAmp = n[1], driveKmh = n[2], driveAmp = n[3],
            sportKmh = n[4], sportAmp = n[5], kickstartKmh = n[6],
            cruiseMode = n[7], cruiseDelaySec = n[8], cruiseBeep = n[9] == 1
        )
    }

    // Each command stores a new motor configuration in flash. Leave untouched groups alone.
    fun changes(old: OpenMiSettings, new: OpenMiSettings): List<String> = buildList {
        if (old.ecoKmh != new.ecoKmh || old.ecoAmp != new.ecoAmp)
            add("mode 1 ${new.ecoKmh} ${new.ecoAmp}")
        if (old.driveKmh != new.driveKmh || old.driveAmp != new.driveAmp)
            add("mode 2 ${new.driveKmh} ${new.driveAmp}")
        if (old.sportKmh != new.sportKmh || old.sportAmp != new.sportAmp)
            add("mode 3 ${new.sportKmh} ${new.sportAmp}")
        if (old.kickstartKmh != new.kickstartKmh) add("kick ${new.kickstartKmh}")
        if (old.cruiseMode != new.cruiseMode || old.cruiseDelaySec != new.cruiseDelaySec ||
            old.cruiseBeep != new.cruiseBeep)
            add("cruise ${new.cruiseMode} ${new.cruiseDelaySec} ${if (new.cruiseBeep) 1 else 0}")
    }
}
