package com.openmi.ride.ui.screens

import com.openmi.ride.vesc.McConfPatch
import com.openmi.ride.vesc.VescValues

/** All coordinates, including the labels and marker, use the same clockwise scale. */
internal object SpeedScale {
    const val start = 150f
    const val sweep = 240f
    const val maximum = 60
    fun fraction(kmh: Float) = if (kmh.isFinite()) (kmh / maximum).coerceIn(0f, 1f) else 0f
    fun angle(kmh: Float) = start + sweep * fraction(kmh)
}

internal fun signedLevel(value: Float, limit: Float): Float =
    if (value.isFinite() && limit > 0f) (value / limit).coerceIn(-1f, 1f) else 0f

internal fun VescValues.instantWhKm(): Float? =
    if (speedKmh > 1.5f) (powerW / speedKmh).takeIf { it.isFinite() } else null

internal fun VescValues.averageWhKm(): Float? =
    if (distanceKm > 0.05f) (wattHours / distanceKm).takeIf { it.isFinite() && it >= 0f } else null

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

    fun record(km: Float): Float {
        if (km.isFinite() && km >= 0f) {
            last?.let { previous -> distance += (km - previous).coerceAtLeast(0f) }
            last = km
        }
        return distance
    }
}
