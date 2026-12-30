package com.openmi.ride.vesc

import androidx.compose.runtime.Immutable

/**
 * Exact 476-byte patch-preserving codec for SmartESC_STM32_v2 app_configuration.
 * Verified offsets against SmartESC_STM32_v2/common_files/src/confgenerator.c.
 */
@Immutable
data class AppConfPatch(
    val rawPayload: ByteArray,
    val controllerId: Int,
    val timeoutMsec: Int,
    val timeoutBrakeCurrent: Float,
    val appToUse: Int,
    val adcCtrlType: Int,
    val adcHyst: Float,
    val adcVoltageStart: Float,
    val adcVoltageEnd: Float,
    val adcVoltageCenter: Float,
    val adcVoltage2Start: Float,
    val adcVoltage2End: Float,
    val adcUseFilter: Boolean,
    val adcSafeStart: Boolean,
    val adcThrottleExp: Float,
    val adcThrottleExpBrake: Float,
    val adcRampTimePos: Float,
    val adcRampTimeNeg: Float
)

object AppConfCodec {
    const val EXPECTED_SIGNATURE: Long = 3733512279L
    const val EXPECTED_LENGTH: Int = 476

    private const val OFF_CONTROLLER_ID = 4
    private const val OFF_TIMEOUT_MSEC = 5
    private const val OFF_TIMEOUT_BRAKE = 9
    private const val OFF_APP_TO_USE = 29
    private const val OFF_ADC_CTRL_TYPE = 86
    private const val OFF_ADC_HYST = 87
    private const val OFF_ADC_V_START = 91
    private const val OFF_ADC_V_END = 95
    private const val OFF_ADC_V_CENTER = 99
    private const val OFF_ADC_V2_START = 103
    private const val OFF_ADC_V2_END = 107
    private const val OFF_ADC_USE_FILTER = 111
    private const val OFF_ADC_SAFE_START = 112
    private const val OFF_ADC_THROTTLE_EXP = 117
    private const val OFF_ADC_THROTTLE_EXP_BRAKE = 121
    private const val OFF_ADC_RAMP_POS = 126
    private const val OFF_ADC_RAMP_NEG = 130

    fun decode(payloadWithOrWithoutCmd: ByteArray): AppConfPatch? {
        val raw = if (payloadWithOrWithoutCmd.size == EXPECTED_LENGTH + 1 &&
            (payloadWithOrWithoutCmd[0].toInt() and 0xFF) == VescCommands.COMM_GET_APPCONF
        ) {
            payloadWithOrWithoutCmd.copyOfRange(1, payloadWithOrWithoutCmd.size)
        } else {
            payloadWithOrWithoutCmd.copyOf()
        }
        if (raw.size < EXPECTED_LENGTH) return null
        val sig = readUint32(raw, 0)
        if (sig != EXPECTED_SIGNATURE) return null

        return AppConfPatch(
            rawPayload = raw,
            controllerId = raw[OFF_CONTROLLER_ID].toInt() and 0xFF,
            timeoutMsec = readUint32(raw, OFF_TIMEOUT_MSEC).toInt(),
            timeoutBrakeCurrent = McConfCodec.readFloat32Auto(raw, OFF_TIMEOUT_BRAKE),
            appToUse = raw[OFF_APP_TO_USE].toInt() and 0xFF,
            adcCtrlType = raw[OFF_ADC_CTRL_TYPE].toInt() and 0xFF,
            adcHyst = McConfCodec.readFloat32Auto(raw, OFF_ADC_HYST),
            adcVoltageStart = McConfCodec.readFloat32Auto(raw, OFF_ADC_V_START),
            adcVoltageEnd = McConfCodec.readFloat32Auto(raw, OFF_ADC_V_END),
            adcVoltageCenter = McConfCodec.readFloat32Auto(raw, OFF_ADC_V_CENTER),
            adcVoltage2Start = McConfCodec.readFloat32Auto(raw, OFF_ADC_V2_START),
            adcVoltage2End = McConfCodec.readFloat32Auto(raw, OFF_ADC_V2_END),
            adcUseFilter = raw[OFF_ADC_USE_FILTER].toInt() != 0,
            adcSafeStart = raw[OFF_ADC_SAFE_START].toInt() != 0,
            adcThrottleExp = McConfCodec.readFloat32Auto(raw, OFF_ADC_THROTTLE_EXP),
            adcThrottleExpBrake = McConfCodec.readFloat32Auto(raw, OFF_ADC_THROTTLE_EXP_BRAKE),
            adcRampTimePos = McConfCodec.readFloat32Auto(raw, OFF_ADC_RAMP_POS),
            adcRampTimeNeg = McConfCodec.readFloat32Auto(raw, OFF_ADC_RAMP_NEG)
        )
    }

    fun encodeForSetAppconf(conf: AppConfPatch): ByteArray {
        val out = conf.rawPayload.copyOf()
        out[OFF_CONTROLLER_ID] = (conf.controllerId and 0xFF).toByte()
        writeUint32(out, OFF_TIMEOUT_MSEC, conf.timeoutMsec.toLong())
        McConfCodec.writeFloat32Auto(out, OFF_TIMEOUT_BRAKE, conf.timeoutBrakeCurrent)
        out[OFF_APP_TO_USE] = (conf.appToUse and 0xFF).toByte()
        out[OFF_ADC_CTRL_TYPE] = (conf.adcCtrlType and 0xFF).toByte()
        McConfCodec.writeFloat32Auto(out, OFF_ADC_HYST, conf.adcHyst)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_V_START, conf.adcVoltageStart)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_V_END, conf.adcVoltageEnd)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_V_CENTER, conf.adcVoltageCenter)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_V2_START, conf.adcVoltage2Start)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_V2_END, conf.adcVoltage2End)
        out[OFF_ADC_USE_FILTER] = if (conf.adcUseFilter) 1 else 0
        out[OFF_ADC_SAFE_START] = if (conf.adcSafeStart) 1 else 0
        McConfCodec.writeFloat32Auto(out, OFF_ADC_THROTTLE_EXP, conf.adcThrottleExp)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_THROTTLE_EXP_BRAKE, conf.adcThrottleExpBrake)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_RAMP_POS, conf.adcRampTimePos)
        McConfCodec.writeFloat32Auto(out, OFF_ADC_RAMP_NEG, conf.adcRampTimeNeg)

        val pl = ByteArray(out.size + 1)
        pl[0] = VescCommands.COMM_SET_APPCONF.toByte()
        out.copyInto(pl, 1)
        return pl
    }

    private fun readUint32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)

    private fun writeUint32(b: ByteArray, off: Int, v: Long) {
        b[off] = ((v shr 24) and 0xFF).toByte()
        b[off + 1] = ((v shr 16) and 0xFF).toByte()
        b[off + 2] = ((v shr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }
}
