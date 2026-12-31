package com.openmi.ride.vesc

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

object VescCommands {
    const val COMM_FW_VERSION: Int = 0
    const val COMM_GET_VALUES: Int = 4
    const val COMM_SET_MCCONF: Int = 13
    const val COMM_GET_MCCONF: Int = 14
    const val COMM_GET_MCCONF_DEFAULT: Int = 15
    const val COMM_SET_APPCONF: Int = 16
    const val COMM_GET_APPCONF: Int = 17
    const val COMM_GET_APPCONF_DEFAULT: Int = 18
    const val COMM_TERMINAL_CMD: Int = 20
    const val COMM_PRINT: Int = 21
    // SmartESC_STM32_v2/common_files/src/VescDatatypes.h: 50 is GET_VALUES_SELECTIVE.
    const val COMM_GET_VALUES_SETUP: Int = 47
    const val COMM_BMS_GET_VALUES: Int = 96
    const val CAMILO_TO_DASH: Int = 201
}

data class VescValues(
    val tempMos: Float = 0f,
    val tempMotor: Float = 0f,
    val currentMotor: Float = 0f,
    val currentIn: Float = 0f,
    val id: Float = 0f,
    val iq: Float = 0f,
    val dutyNow: Float = 0f,
    val erpm: Float = 0f,
    val vIn: Float = 0f,
    val ampHours: Float = 0f,
    val ampHoursCharged: Float = 0f,
    val wattHours: Float = 0f,
    val wattHoursCharged: Float = 0f,
    val tachometer: Int = 0,
    val tachometerAbs: Int = 0,
    val faultCode: Int = 0,
    val speedKmh: Float = 0f,
    val batteryLevel: Float = 0f,
    val distanceKm: Float = 0f,
    val timestampMs: Long = 0L
) {
    val powerW: Float get() = vIn * currentIn
}

data class SetupReadings(
    val remainingWh: Float,
    val odometerMeters: Long,
    val uptimeMs: Long
)

data class BmsValues(
    val vTot: Float = 0f,
    val vCharge: Float = 0f,
    val current: Float = 0f,
    val ahCnt: Float = 0f,
    val whCnt: Float = 0f,
    val cellsMv: List<Int> = emptyList(),
    val temp1C: Float = 0f,
    val temp2C: Float = 0f,
    val humidityPct: Float = 0f,
    val tempHumC: Float = 0f,
    val tempMaxCellC: Float = 0f,
    val socPct: Float = 0f,
    val sohPct: Float = 100f
) {
    val minCellMv: Int get() = cellsMv.minOrNull() ?: 0
    val maxCellMv: Int get() = cellsMv.maxOrNull() ?: 0
    val spreadMv: Int get() = if (cellsMv.isEmpty()) 0 else (maxCellMv - minCellMv)
    val powerW: Float get() = vTot * current
}

data class DashState(
    val mode: Int = 3, // 1=ECO, 2=DRIVE, 3=SPORT
    val batteryPct: Int = 0,
    val headlightOn: Boolean = false,
    val speedKmh: Int = 0,
    val faultCode: Int = 0,
    val charging: Boolean = false
)

data class OpenMiSettings(
    val ecoKmh: Int = 16,
    val ecoAmp: Int = 13,
    val driveKmh: Int = 25,
    val driveAmp: Int = 20,
    val sportKmh: Int = 1337,
    val sportAmp: Int = 28,
    val kickstartKmh: Int = 3,
    val cruiseMode: Int = 2, // 0=Off, 1=Time, 2=Double-Tap
    val cruiseDelaySec: Int = 1,
    val cruiseBeep: Boolean = true
)

object VescProtocol {
    fun crc16(data: ByteArray, offset: Int = 0, length: Int = data.size): Int {
        var crc = 0
        for (i in offset until (offset + length)) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            for (b in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) {
                    ((crc shl 1) xor 0x1021) and 0xFFFF
                } else {
                    (crc shl 1) and 0xFFFF
                }
            }
        }
        return crc and 0xFFFF
    }

    fun pack(payload: ByteArray): ByteArray {
        val len = payload.size
        val crc = crc16(payload)
        return if (len <= 255) {
            ByteArray(len + 5).apply {
                this[0] = 0x02
                this[1] = len.toByte()
                payload.copyInto(this, 2)
                this[len + 2] = ((crc shr 8) and 0xFF).toByte()
                this[len + 3] = (crc and 0xFF).toByte()
                this[len + 4] = 0x03
            }
        } else {
            ByteArray(len + 6).apply {
                this[0] = 0x03
                this[1] = ((len shr 8) and 0xFF).toByte()
                this[2] = (len and 0xFF).toByte()
                payload.copyInto(this, 3)
                this[len + 3] = ((crc shr 8) and 0xFF).toByte()
                this[len + 4] = (crc and 0xFF).toByte()
                this[len + 5] = 0x03
            }
        }
    }

    fun parseValues(pl: ByteArray, wheelDiamM: Float = 0.241f, poles: Int = 30): VescValues? {
        if (pl.size < 54 || (pl[0].toInt() and 0xFF) != VescCommands.COMM_GET_VALUES) return null
        val bb = ByteBuffer.wrap(pl).order(ByteOrder.BIG_ENDIAN)
        bb.position(1)
        val tempMos = bb.short / 10f
        val tempMotor = bb.short / 10f
        val currentMotor = bb.int / 100f
        val currentIn = bb.int / 100f
        val id = bb.int / 100f
        val iq = bb.int / 100f
        val duty = bb.short / 1000f
        val erpm = bb.int.toFloat()
        val vIn = bb.short / 10f
        val ah = bb.int / 10000f
        val ahChg = bb.int / 10000f
        val wh = bb.int / 10000f
        val whChg = bb.int / 10000f
        val tacho = bb.int
        val tachoAbs = bb.int
        val fault = pl[53].toInt() and 0xFF

        val rpm = abs(erpm) / (poles / 2f).coerceAtLeast(1f)
        val speedKmh = (rpm * Math.PI.toFloat() * wheelDiamM) / 60f * 3.6f
        val distKm = (abs(tachoAbs) * Math.PI.toFloat() * wheelDiamM / (3f * poles)) / 1000f

        return VescValues(
            tempMos = tempMos,
            tempMotor = tempMotor,
            currentMotor = currentMotor,
            currentIn = currentIn,
            id = id,
            iq = iq,
            dutyNow = duty,
            erpm = erpm,
            vIn = vIn,
            ampHours = ah,
            ampHoursCharged = ahChg,
            wattHours = wh,
            wattHoursCharged = whChg,
            tachometer = tacho,
            tachometerAbs = tachoAbs,
            faultCode = fault,
            speedKmh = speedKmh,
            distanceKm = distKm,
            timestampMs = System.currentTimeMillis()
        )
    }

    // Full, non-selective SmartESC reply (VescCommand.c, mask bits 19–21).
    // Reject partial/other layouts instead of reading counters at guessed offsets.
    fun parseSetup(pl: ByteArray): SetupReadings? {
        if (pl.size != 70 || pl[0].toInt() != VescCommands.COMM_GET_VALUES_SETUP) return null
        val bb = ByteBuffer.wrap(pl).order(ByteOrder.BIG_ENDIAN)
        return SetupReadings(
            remainingWh = bb.getInt(58) / 1000f,
            odometerMeters = bb.getInt(62).toLong() and 0xffffffffL,
            uptimeMs = bb.getInt(66).toLong() and 0xffffffffL
        )
    }

    fun parseBmsValues(pl: ByteArray): BmsValues? {
        if (pl.size < 27 || (pl[0].toInt() and 0xFF) != VescCommands.COMM_BMS_GET_VALUES) return null
        val bb = ByteBuffer.wrap(pl).order(ByteOrder.BIG_ENDIAN)
        bb.position(1)
        val vTot = bb.int / 1_000_000f
        val vCharge = bb.int / 1_000_000f
        val iIn = bb.int / 1_000_000f
        bb.int // iInIc
        // bms_fill_vesc_values uses milliamp-hours and milliwatt-hours.
        val ahCnt = bb.int / 1000f
        val whCnt = bb.int / 1000f
        val cellNum = bb.get().toInt() and 0xFF
        if (cellNum <= 0 || cellNum > 24 || pl.size < 26 + cellNum * 2) return null
        val cells = ArrayList<Int>(cellNum)
        for (i in 0 until cellNum) {
            cells.add(bb.short.toInt() and 0xFFFF)
        }
        // Skip balance flags
        if (bb.remaining() >= cellNum) {
            bb.position(bb.position() + cellNum)
        }
        var t1 = 0f
        var t2 = 0f
        var hum = 0f
        var tempHum = 0f
        var tempMaxCell = 0f
        var soc = 0f
        var soh = 100f
        if (bb.remaining() >= 1) {
            val tNum = bb.get().toInt() and 0xFF
            if (tNum >= 1 && bb.remaining() >= 2) {
                t1 = bb.short / 100f
                for (i in 1 until tNum) {
                    if (bb.remaining() >= 2) {
                        val tv = bb.short / 100f
                        if (i == 1) t2 = tv
                    }
                }
            }
            if (bb.remaining() >= 2) {
                val tIc = bb.short / 100f
                if (t2 == 0f) t2 = tIc
            }
            if (bb.remaining() >= 6) {
                hum = bb.short / 100f
                tempHum = bb.short / 100f
                tempMaxCell = bb.short / 100f
            }
            if (bb.remaining() >= 4) {
                soc = bb.short / 10f
                soh = bb.short / 10f
            }
        }
        return BmsValues(
            vTot = vTot,
            vCharge = vCharge,
            current = iIn,
            ahCnt = ahCnt,
            whCnt = whCnt,
            cellsMv = cells,
            temp1C = t1,
            temp2C = t2,
            humidityPct = hum,
            tempHumC = tempHum,
            tempMaxCellC = if (tempMaxCell != 0f) tempMaxCell else maxOf(t1, t2),
            socPct = soc.coerceIn(0f, 100f),
            sohPct = soh.coerceIn(0f, 100f)
        )
    }

    fun parseDashState(pl: ByteArray): DashState? {
        if (pl.size < 8 || (pl[0].toInt() and 0xFF) != VescCommands.CAMILO_TO_DASH) return null
        val rawMode = pl[1].toInt() and 0xFF
        val mode = when (rawMode and 0x07) {
            2 -> 1 // Eco
            1 -> 2 // Drive
            4 -> 3 // Sport
            else -> 0 // No valid mode bits
        }
        val flags = pl[7].toInt() and 0xFF
        return DashState(
            mode = mode,
            batteryPct = (pl[2].toInt() and 0xFF).coerceIn(0, 100),
            headlightOn = pl[3].toInt() != 0,
            speedKmh = pl[5].toInt() and 0xFF,
            faultCode = pl[6].toInt() and 0xFF,
            charging = (flags and 0x01) != 0
        )
    }

    fun faultName(code: Int): String = when (code) {
        0 -> "OK"
        1 -> "OVER_VOLTAGE"
        2 -> "UNDER_VOLTAGE"
        3 -> "DRV"
        4 -> "ABS_OVER_CURRENT"
        5 -> "OVER_TEMP_FET"
        6 -> "OVER_TEMP_MOTOR"
        else -> "FAULT_$code"
    }
}

class VescStreamParser(private val onPacket: (ByteArray) -> Unit) {
    private val buf = ByteArray(2048)
    private var len = 0

    fun feed(chunk: ByteArray) {
        for (b in chunk) {
            if (len < buf.size) {
                buf[len++] = b
            } else {
                len = 0
            }
        }
        drain()
    }

    private fun drain() {
        var pos = 0
        while (pos < len) {
            val start = buf[pos].toInt() and 0xFF
            if (start != 0x02 && start != 0x03) {
                pos++
                continue
            }
            val hdrLen = if (start == 0x02) 2 else 3
            if (pos + hdrLen > len) break
            val payloadLen = if (start == 0x02) {
                buf[pos + 1].toInt() and 0xFF
            } else {
                ((buf[pos + 1].toInt() and 0xFF) shl 8) or (buf[pos + 2].toInt() and 0xFF)
            }
            if (payloadLen <= 0 || payloadLen > 1200) {
                pos++
                continue
            }
            val frameLen = hdrLen + payloadLen + 3
            if (pos + frameLen > len) break

            val endByte = buf[pos + frameLen - 1].toInt() and 0xFF
            val rxCrc = ((buf[pos + hdrLen + payloadLen].toInt() and 0xFF) shl 8) or
                (buf[pos + hdrLen + payloadLen + 1].toInt() and 0xFF)
            val calcCrc = VescProtocol.crc16(buf, pos + hdrLen, payloadLen)

            if (endByte == 0x03 && rxCrc == calcCrc) {
                val payload = buf.copyOfRange(pos + hdrLen, pos + hdrLen + payloadLen)
                onPacket(payload)
                pos += frameLen
            } else {
                pos++
            }
        }
        if (pos > 0) {
            val rem = len - pos
            if (rem > 0) buf.copyInto(buf, 0, pos, len)
            len = rem
        }
    }

    fun reset() {
        len = 0
    }
}
