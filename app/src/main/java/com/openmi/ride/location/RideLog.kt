package com.openmi.ride.location

import com.openmi.ride.vesc.VescValues
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Each trip has a GPS track and an independent stream of valid ESC samples, including stops. */
internal class RideLog private constructor(val folder: File, scope: CoroutineScope, onError: (Throwable) -> Unit) {
    private val queue = Channel<Any>(capacity = 512)
    private val writer = scope.launch(Dispatchers.IO) {
        try {
            check(folder.mkdirs()) { "Cannot create ride folder" }
            folder.resolve(ROUTE).bufferedWriter().use { track ->
                folder.resolve(TELEMETRY).bufferedWriter().use { log ->
                    track.write(ROUTE_HEADER)
                    log.write(TELEMETRY_HEADER)
                    var packets = 0
                    for (sample in queue) {
                        when (sample) {
                            is RidePoint -> {
                                track.write(sample.toCsv())
                                track.flush()
                            }
                            is VescValues -> {
                                log.write(sample.toCsv())
                                if (++packets % 5 == 0) log.flush()
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            queue.close()
            onError(e)
        }
    }

    private fun add(value: Any) {
        if (queue.trySend(value).isFailure) queue.close(IOException("Ride log queue full"))
    }

    fun location(point: RidePoint) = add(point)
    fun telemetry(values: VescValues) {
        if (values.timestampMs > 0L) add(values)
    }

    fun finish(): Job {
        queue.close()
        return writer
    }

    companion object {
        const val ROUTE = "route.csv"
        const val TELEMETRY = "telemetry.csv"
        const val ROUTE_HEADER = "ms_today;input_voltage;temp_mos_max;current_in;watt_hours_used;speed_meters_per_sec;gnss_lat;gnss_lon;gnss_gVel;timestamp_ms\n"
        const val TELEMETRY_HEADER = "timestamp_ms;input_voltage;current_in;current_motor;power_w;speed_kmh;duty;erpm;temp_mos;temp_motor;ah;ah_charged;wh;wh_charged;distance_km;fault\n"

        fun start(root: File, scope: CoroutineScope, onError: (Throwable) -> Unit): RideLog {
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.ROOT).format(Date())
            return RideLog(root.resolve("ride_$stamp"), scope, onError)
        }

        fun sessions(root: File): List<File> =
            root.listFiles()?.filter {
                it.isDirectory && it.name.startsWith("ride_") &&
                    (it.resolve(ROUTE).isFile || it.resolve(TELEMETRY).isFile)
            }?.sortedByDescending { it.name }.orEmpty()

        fun export(folder: File, stream: java.io.OutputStream) {
            ZipOutputStream(stream.buffered()).use { zip ->
                for (name in listOf(ROUTE, TELEMETRY)) {
                    val source = folder.resolve(name)
                    if (source.isFile) {
                        zip.putNextEntry(ZipEntry(name))
                        source.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
    }
}

private fun RidePoint.toCsv() = String.format(
    Locale.US, "%d;%.2f;%.1f;%.2f;%.3f;%.3f;%.7f;%.7f;%.3f;%d\n",
    timestampMs % 86_400_000L, vIn, tempMos, currentIn, whUsed,
    escSpeedKmh / 3.6f, lat, lon, gpsSpeedKmh / 3.6f, timestampMs
)

private fun VescValues.toCsv() = listOf(timestampMs, vIn, currentIn, currentMotor, powerW, speedKmh,
    dutyNow, erpm, tempMos, tempMotor, ampHours, ampHoursCharged, wattHours, wattHoursCharged,
    distanceKm, faultCode).joinToString(separator = ";", postfix = "\n")
