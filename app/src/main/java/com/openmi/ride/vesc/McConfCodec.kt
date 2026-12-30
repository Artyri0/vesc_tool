package com.openmi.ride.vesc

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Exact byte-for-byte patch-preserving codec for SmartESC_STM32_v2 mc_configuration (484 bytes).
 * Preserves all untouched bytes from the scooter's live COMM_GET_MCCONF buffer so zero unknown
 * parameters can ever be corrupted when writing COMM_SET_MCCONF.
 */
data class McConfPatch(
    val rawPayload: ByteArray, // 484 bytes starting with MCCONF_SIGNATURE (0x968A9B08)
    val motorType: Int = 2,    // 0=BLDC, 1=DC, 2=FOC
    val sensorMode: Int = 2,   // 0=Sensorless, 1=Sensored, 2=Hybrid
    val motorCurrentMax: Float,
    val motorCurrentMin: Float,
    val batteryCurrentMax: Float,
    val batteryCurrentMin: Float,
    val absCurrentMax: Float = 130f,
    val minVin: Float = 8f,
    val maxVin: Float = 57f,
    val batteryCutStart: Float,
    val batteryCutEnd: Float,
    val tempFetStart: Float,
    val tempFetEnd: Float,
    val tempMotorStart: Float = 85f,
    val tempMotorEnd: Float = 100f,
    val maxDuty: Float,
    val wattMax: Float = 15000f,
    val wattMin: Float = -15000f,
    val dutyStart: Float,
    val focSensorMode: Int = 2, // 0=Sensorless, 1=Encoder, 2=Hall, 3=HFI
    val focMotorR: Float = 0f,
    val focMotorL: Float = 0f,
    val focFluxLinkage: Float = 0f,
    val fwCurrentMax: Float,
    val fwDutyStart: Float,
    val fwRampTime: Float,
    val hallTable: List<Int>,
    val motorPoles: Int,
    val wheelDiameterM: Float,
    val batteryCells: Int,
    val batteryAh: Float
)

object McConfCodec {
    const val EXPECTED_SIGNATURE: Long = 0x968A9B08L
    const val EXPECTED_LENGTH: Int = 484

    // Verified offsets from confgenerator.c against live backups/mcconf.bin
    private const val OFF_MOTOR_TYPE = 6
    private const val OFF_SENSOR_MODE = 7
    private const val OFF_L_CURRENT_MAX = 8
    private const val OFF_L_CURRENT_MIN = 12
    private const val OFF_L_IN_CURRENT_MAX = 16
    private const val OFF_L_IN_CURRENT_MIN = 20
    private const val OFF_L_ABS_CURRENT_MAX = 24
    private const val OFF_L_MIN_VIN = 46
    private const val OFF_L_MAX_VIN = 50
    private const val OFF_L_BATTERY_CUT_START = 54
    private const val OFF_L_BATTERY_CUT_END = 58
    private const val OFF_L_TEMP_FET_START = 63
    private const val OFF_L_TEMP_FET_END = 65
    private const val OFF_L_TEMP_MOTOR_START = 67
    private const val OFF_L_TEMP_MOTOR_END = 69
    private const val OFF_L_MAX_DUTY = 75
    private const val OFF_L_WATT_MAX = 77
    private const val OFF_L_WATT_MIN = 81
    private const val OFF_L_DUTY_START = 89
    private const val OFF_FOC_SENSOR_MODE = 172
    private const val OFF_FOC_MOTOR_L = 181
    private const val OFF_FOC_MOTOR_R = 189
    private const val OFF_FOC_MOTOR_FLUX_LINKAGE = 193
    private const val OFF_FOC_HALL_TABLE = 237
    private const val OFF_FOC_FW_CURRENT_MAX = 318
    private const val OFF_FOC_FW_DUTY_START = 322
    private const val OFF_FOC_FW_RAMP_TIME = 324
    private const val OFF_SI_MOTOR_POLES = 455
    private const val OFF_SI_WHEEL_DIAMETER = 460
    private const val OFF_SI_BATTERY_CELLS = 465
    private const val OFF_SI_BATTERY_AH = 466

    fun decode(payloadWithOrWithoutCmd: ByteArray): McConfPatch? {
        val raw = if (payloadWithOrWithoutCmd.size == EXPECTED_LENGTH + 1 &&
            (payloadWithOrWithoutCmd[0].toInt() and 0xFF) == VescCommands.COMM_GET_MCCONF
        ) {
            payloadWithOrWithoutCmd.copyOfRange(1, payloadWithOrWithoutCmd.size)
        } else {
            payloadWithOrWithoutCmd.copyOf()
        }

        if (raw.size < EXPECTED_LENGTH) return null
        val sig = readUint32(raw, 0)
        if (sig != EXPECTED_SIGNATURE) return null

        val halls = (0 until 8).map { raw[OFF_FOC_HALL_TABLE + it].toInt() and 0xFF }
        return McConfPatch(
            rawPayload = raw,
            motorType = raw[OFF_MOTOR_TYPE].toInt() and 0xFF,
            sensorMode = raw[OFF_SENSOR_MODE].toInt() and 0xFF,
            motorCurrentMax = readFloat32Auto(raw, OFF_L_CURRENT_MAX),
            motorCurrentMin = readFloat32Auto(raw, OFF_L_CURRENT_MIN),
            batteryCurrentMax = readFloat32Auto(raw, OFF_L_IN_CURRENT_MAX),
            batteryCurrentMin = readFloat32Auto(raw, OFF_L_IN_CURRENT_MIN),
            absCurrentMax = readFloat32Auto(raw, OFF_L_ABS_CURRENT_MAX),
            minVin = readFloat32Auto(raw, OFF_L_MIN_VIN),
            maxVin = readFloat32Auto(raw, OFF_L_MAX_VIN),
            batteryCutStart = readFloat32Auto(raw, OFF_L_BATTERY_CUT_START),
            batteryCutEnd = readFloat32Auto(raw, OFF_L_BATTERY_CUT_END),
            tempFetStart = readFloat16(raw, OFF_L_TEMP_FET_START, 10f),
            tempFetEnd = readFloat16(raw, OFF_L_TEMP_FET_END, 10f),
            tempMotorStart = readFloat16(raw, OFF_L_TEMP_MOTOR_START, 10f),
            tempMotorEnd = readFloat16(raw, OFF_L_TEMP_MOTOR_END, 10f),
            maxDuty = readFloat16(raw, OFF_L_MAX_DUTY, 10000f),
            wattMax = readFloat32Auto(raw, OFF_L_WATT_MAX),
            wattMin = readFloat32Auto(raw, OFF_L_WATT_MIN),
            dutyStart = readFloat16(raw, OFF_L_DUTY_START, 10000f),
            focSensorMode = raw[OFF_FOC_SENSOR_MODE].toInt() and 0xFF,
            focMotorR = readFloat32Auto(raw, OFF_FOC_MOTOR_R),
            focMotorL = readFloat32Auto(raw, OFF_FOC_MOTOR_L),
            focFluxLinkage = readFloat32Auto(raw, OFF_FOC_MOTOR_FLUX_LINKAGE),
            fwCurrentMax = readFloat32Auto(raw, OFF_FOC_FW_CURRENT_MAX),
            fwDutyStart = readFloat16(raw, OFF_FOC_FW_DUTY_START, 10000f),
            fwRampTime = readFloat16(raw, OFF_FOC_FW_RAMP_TIME, 1000f),
            hallTable = halls,
            motorPoles = raw[OFF_SI_MOTOR_POLES].toInt() and 0xFF,
            wheelDiameterM = readFloat32Auto(raw, OFF_SI_WHEEL_DIAMETER),
            batteryCells = raw[OFF_SI_BATTERY_CELLS].toInt() and 0xFF,
            batteryAh = readFloat32Auto(raw, OFF_SI_BATTERY_AH)
        )
    }

    fun encodeForSetMcconf(conf: McConfPatch): ByteArray {
        val out = conf.rawPayload.copyOf()
        out[OFF_MOTOR_TYPE] = (conf.motorType and 0xFF).toByte()
        out[OFF_SENSOR_MODE] = (conf.sensorMode and 0xFF).toByte()
        writeFloat32Auto(out, OFF_L_CURRENT_MAX, conf.motorCurrentMax)
        writeFloat32Auto(out, OFF_L_CURRENT_MIN, conf.motorCurrentMin)
        writeFloat32Auto(out, OFF_L_IN_CURRENT_MAX, conf.batteryCurrentMax)
        writeFloat32Auto(out, OFF_L_IN_CURRENT_MIN, conf.batteryCurrentMin)
        writeFloat32Auto(out, OFF_L_ABS_CURRENT_MAX, conf.absCurrentMax)
        writeFloat32Auto(out, OFF_L_MIN_VIN, conf.minVin)
        writeFloat32Auto(out, OFF_L_MAX_VIN, conf.maxVin)
        writeFloat32Auto(out, OFF_L_BATTERY_CUT_START, conf.batteryCutStart)
        writeFloat32Auto(out, OFF_L_BATTERY_CUT_END, conf.batteryCutEnd)
        writeFloat16(out, OFF_L_TEMP_FET_START, conf.tempFetStart, 10f)
        writeFloat16(out, OFF_L_TEMP_FET_END, conf.tempFetEnd, 10f)
        writeFloat16(out, OFF_L_TEMP_MOTOR_START, conf.tempMotorStart, 10f)
        writeFloat16(out, OFF_L_TEMP_MOTOR_END, conf.tempMotorEnd, 10f)
        writeFloat16(out, OFF_L_MAX_DUTY, conf.maxDuty, 10000f)
        writeFloat32Auto(out, OFF_L_WATT_MAX, conf.wattMax)
        writeFloat32Auto(out, OFF_L_WATT_MIN, conf.wattMin)
        writeFloat16(out, OFF_L_DUTY_START, conf.dutyStart, 10000f)
        out[OFF_FOC_SENSOR_MODE] = (conf.focSensorMode and 0xFF).toByte()
        writeFloat32Auto(out, OFF_FOC_MOTOR_R, conf.focMotorR)
        writeFloat32Auto(out, OFF_FOC_MOTOR_L, conf.focMotorL)
        writeFloat32Auto(out, OFF_FOC_MOTOR_FLUX_LINKAGE, conf.focFluxLinkage)
        writeFloat32Auto(out, OFF_FOC_FW_CURRENT_MAX, conf.fwCurrentMax)
        writeFloat16(out, OFF_FOC_FW_DUTY_START, conf.fwDutyStart, 10000f)
        writeFloat16(out, OFF_FOC_FW_RAMP_TIME, conf.fwRampTime, 1000f)
        for (i in 0 until minOf(8, conf.hallTable.size)) {
            out[OFF_FOC_HALL_TABLE + i] = (conf.hallTable[i] and 0xFF).toByte()
        }
        out[OFF_SI_MOTOR_POLES] = (conf.motorPoles and 0xFF).toByte()
        writeFloat32Auto(out, OFF_SI_WHEEL_DIAMETER, conf.wheelDiameterM)
        out[OFF_SI_BATTERY_CELLS] = (conf.batteryCells and 0xFF).toByte()
        writeFloat32Auto(out, OFF_SI_BATTERY_AH, conf.batteryAh)

        val packetPayload = ByteArray(out.size + 1)
        packetPayload[0] = VescCommands.COMM_SET_MCCONF.toByte()
        out.copyInto(packetPayload, 1)
        return packetPayload
    }

    private fun readUint32(b: ByteArray, off: Int): Long {
        return ((b[off].toLong() and 0xFF) shl 24) or
            ((b[off + 1].toLong() and 0xFF) shl 16) or
            ((b[off + 2].toLong() and 0xFF) shl 8) or
            (b[off + 3].toLong() and 0xFF)
    }

    private fun writeUint32(b: ByteArray, off: Int, v: Long) {
        b[off] = ((v shr 24) and 0xFF).toByte()
        b[off + 1] = ((v shr 16) and 0xFF).toByte()
        b[off + 2] = ((v shr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }

    fun readFloat16(b: ByteArray, off: Int, scale: Float): Float {
        val raw = ((b[off].toInt() shl 8) or (b[off + 1].toInt() and 0xFF)).toShort().toInt()
        return raw / scale
    }

    fun writeFloat16(b: ByteArray, off: Int, value: Float, scale: Float) {
        val iv = (value * scale).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
        b[off] = ((iv shr 8) and 0xFF).toByte()
        b[off + 1] = (iv and 0xFF).toByte()
    }

    fun readFloat32Auto(b: ByteArray, off: Int): Float {
        val res = readUint32(b, off)
        var e = ((res shr 23) and 0xFF).toInt()
        val sigI = (res and 0x7FFFFFL).toInt()
        val neg = (res and (1L shl 31)) != 0L
        var sig = 0.0
        if (e != 0 || sigI != 0) {
            sig = sigI / (8388608.0 * 2.0) + 0.5
            e -= 126
        }
        if (neg) sig = -sig
        return (sig * 2.0.pow(e.toDouble())).toFloat()
    }

    fun writeFloat32Auto(b: ByteArray, off: Int, number: Float) {
        if (abs(number) < 1.5e-38f) {
            writeUint32(b, off, 0L)
            return
        }
        val neg = number < 0f
        var mag = abs(number.toDouble())
        var e = (kotlin.math.floor(ln(mag) / ln(2.0))).toInt() + 1
        var sig = mag / 2.0.pow(e.toDouble())
        if (sig >= 1.0) {
            sig *= 0.5
            e += 1
        } else if (sig < 0.5) {
            sig *= 2.0
            e -= 1
        }
        val sigAbs = ((sig - 0.5) * 2.0 * 8388608.0).roundToInt().coerceIn(0, 0x7FFFFF)
        val eShift = ((e + 126) and 0xFF).toLong() shl 23
        val negBit = if (neg) (1L shl 31) else 0L
        writeUint32(b, off, negBit or eShift or sigAbs.toLong())
    }
}
