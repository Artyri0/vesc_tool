package com.openmi.ride.ui.screens

import com.openmi.ride.vesc.McConfPatch
import com.openmi.ride.vesc.VescValues

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

// VESC Tool mobile/RtDataSetup.qml uses clockwise degrees from twelve o’clock.
// Compose measures from three o’clock. Keep the sign of the sweep on the right dials.
internal data class GaugeScale(
    val min: Int, val max: Int, val step: Int, val start: Float, val sweep: Float
) {
    fun fraction(value: Float): Float =
        if (value.isFinite()) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0f

    fun angle(value: Float) = start + sweep * fraction(value)

    fun marks(): List<Int> {
        val first = ceil(min.toDouble() / step).toInt() * step
        return (listOf(min) + (first..max step step).filter {
            it == 0 || minOf(it - min, max - it) >= step * .6f
        } + max).distinct()
    }

    companion object {
        // -225° in VESC is 45° on a Compose canvas. The right quadrant stays free for the battery.
        fun speed(signed: Boolean, peak: Float): GaugeScale {
            val extent = maxOf(if (signed) 30 else 60, ceil(abs(peak) / 10f).toInt() * 10)
            val tick = ceil(extent / (if (signed) 50f else 100f)).toInt() * 10
            val upper = ceil(extent.toFloat() / tick).toInt() * tick
            return GaugeScale(if (signed) -upper else 0, upper, tick, 45f, 270f)
        }
        val battery = GaugeScale(0, 100, 10, 45f, 270f)
        val duty = GaugeScale(-100, 100, 25, 120f, -225f)
        val consumption = GaugeScale(-50, 50, 10, -217f, 254f)

        fun current(mc: McConfPatch?): GaugeScale {
            if (mc == null || mc.motorCurrentMax !in 1f..1000f || mc.motorCurrentMin !in -1000f..0f)
                return GaugeScale(-60, 60, 15, 60f, 225f)
            val low = floor(mc.motorCurrentMin / 5).toInt() * 5
            val high = ceil(mc.motorCurrentMax / 5).toInt() * 5
            return GaugeScale(low, high, ceil((high - low) / 40f).toInt() * 5, 60f, 225f)
        }

        fun power(mc: McConfPatch?, volts: Float?): GaugeScale {
            if (mc != null && volts != null && volts in 1f..200f) {
                val low = maxOf(volts * maxOf(mc.batteryCurrentMin, mc.motorCurrentMin), mc.wattMin)
                val high = minOf(volts * minOf(mc.batteryCurrentMax, mc.motorCurrentMax), mc.wattMax)
                if (low in -200000f..0f && high in 1f..200000f) {
                    val from = floor(low / 1000).toInt() * 1000
                    val to = ceil(high / 1000).toInt() * 1000
                    return GaugeScale(from, to, ceil((to - from) / 5000f).toInt() * 1000, 130f, 280f)
                }
            }
            return GaugeScale(-1000, 1000, 1000, 130f, 280f)
        }

        fun temperature(limit: Float?, motor: Boolean): GaugeScale {
            val high = ceil((limit?.takeIf { it in 10f..250f } ?: 100f) / 5).toInt() * 5
            val step = ceil(high / 50f).toInt() * 5
            return if (motor) GaugeScale(0, high, step, 105f, -225f)
            else GaugeScale(0, high, step, 75f, 225f)
        }
    }
}

internal fun VescValues.instantWhKm(): Float? =
    if (speedKmh > 1.5f) (powerW / speedKmh).takeIf { it.isFinite() } else null

internal fun VescValues.averageWhKm(): Float? =
    if (distanceKm > 0.05f) ((wattHours - wattHoursCharged) / distanceKm).takeIf { it.isFinite() } else null

internal fun estimateRange(soc: Float?, average: Float?, config: McConfPatch?): Float? {
    if (soc == null || soc !in 0f..100f || average == null || !average.isFinite() || average <= 4f) return null
    // Nominal cell voltage for the scooter's Li-ion pack. Retain the old usable
    // energy estimate until the controller reports a valid pack configuration.
    val capacity = if (config != null && config.batteryCells in 1..32 && config.batteryAh in 0.1f..500f) {
        config.batteryCells * config.batteryAh * 3.6f
    } else 280f
    return capacity * (soc / 100f) / average
}

/** Accumulate distance since the first ESC sample in this app session, including across tab changes. */
internal class TripCounter {
    private var last: Float? = null
    private var distance = 0f

    fun skipGap() { last = null }

    fun record(km: Float): Float {
        if (km.isFinite() && km >= 0f) {
            last?.let { previous -> distance += (km - previous).coerceAtLeast(0f) }
            last = km
        }
        return distance
    }
}
