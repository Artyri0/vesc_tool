package com.openmi.ride.location

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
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
import kotlin.math.*

data class RidePreview(
    val id: String,
    val displayDate: String,
    val displayTime: String,
    val distanceKm: Float,
    val pointCount: Int,
    val normalizedPoints: List<Pair<Float, Float>>,
    val sourceFolder: File? = null,
    val gpsFile: File? = null,
    val telemetryFile: File? = null
)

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

        /**
         * Publishes finished ride CSVs into public Documents/OpenMi/logs/{telemetry,gps}
         * using MediaStore on Android 10+ (zero runtime storage permissions needed).
         */
        fun publishToDocuments(context: Context, folder: File) {
            val baseName = "${folder.name}.csv"
            val gpsSrc = folder.resolve(ROUTE)
            val telSrc = folder.resolve(TELEMETRY)
            if (gpsSrc.isFile && gpsSrc.length() > ROUTE_HEADER.length) {
                writePublicDocument(context, "OpenMi/logs/gps", baseName, gpsSrc)
            }
            if (telSrc.isFile && telSrc.length() > TELEMETRY_HEADER.length) {
                writePublicDocument(context, "OpenMi/logs/telemetry", baseName, telSrc)
            }
        }

        private fun writePublicDocument(context: Context, subPath: String, fileName: String, source: File) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val resolver = context.contentResolver
                    val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$subPath"
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return
                    resolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), subPath)
                    dir.mkdirs()
                    source.copyTo(dir.resolve(fileName), overwrite = true)
                }
            }
        }

        /**
         * Auto-discovers rides from both app storage and Documents/OpenMi/logs/{gps,telemetry}
         * and extracts lightweight normalized route thumbnails + date/time/distance metadata.
         */
        fun discoverRides(appLogRoot: File): List<RidePreview> {
            val byId = LinkedHashMap<String, Triple<File?, File?, File?>>() // id -> (folder, gpsFile, telFile)

            for (dir in sessions(appLogRoot)) {
                val gps = dir.resolve(ROUTE).takeIf { it.isFile }
                val tel = dir.resolve(TELEMETRY).takeIf { it.isFile }
                byId[dir.name] = Triple(dir, gps, tel)
            }

            @Suppress("DEPRECATION")
            val docsBase = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "OpenMi/logs")
            val docsGpsDir = docsBase.resolve("gps")
            val docsTelDir = docsBase.resolve("telemetry")
            docsGpsDir.listFiles()?.filter { it.isFile && it.name.endsWith(".csv") }?.forEach { f ->
                val id = f.name.removeSuffix(".csv")
                if (id !in byId) {
                    val tel = docsTelDir.resolve(f.name).takeIf { it.isFile }
                    byId[id] = Triple(null, f, tel)
                }
            }

            return byId.entries
                .sortedByDescending { it.key }
                .map { (id, triple) ->
                    val (folder, gpsFile, telFile) = triple
                    buildPreview(id, folder, gpsFile, telFile)
                }
        }

        private fun buildPreview(id: String, folder: File?, gpsFile: File?, telFile: File?): RidePreview {
            val (dateStr, timeStr) = formatRideStamp(id)
            val rawCoords = ArrayList<Pair<Double, Double>>()
            var distM = 0.0
            if (gpsFile != null && gpsFile.isFile) {
                runCatching {
                    gpsFile.bufferedReader().useLines { seq ->
                        var first = true
                        var prevLat = 0.0
                        var prevLon = 0.0
                        var hasPrev = false
                        for (line in seq) {
                            if (first) { first = false; continue }
                            val parts = line.split(';')
                            if (parts.size < 8) continue
                            val lat = parts[6].toDoubleOrNull() ?: continue
                            val lon = parts[7].toDoubleOrNull() ?: continue
                            if (lat == 0.0 && lon == 0.0) continue
                            if (hasPrev) {
                                val d = haversineM(prevLat, prevLon, lat, lon)
                                if (d in 1.0..150.0) distM += d
                            }
                            prevLat = lat; prevLon = lon; hasPrev = true
                            rawCoords.add(lat to lon)
                        }
                    }
                }
            }
            val normalized = normalizeTrack(rawCoords, maxPoints = 64)
            return RidePreview(
                id = id,
                displayDate = dateStr,
                displayTime = timeStr,
                distanceKm = (distM / 1000.0).toFloat(),
                pointCount = rawCoords.size,
                normalizedPoints = normalized,
                sourceFolder = folder,
                gpsFile = gpsFile,
                telemetryFile = telFile
            )
        }

        private fun formatRideStamp(id: String): Pair<String, String> {
            val clean = id.removePrefix("ride_")
            val parts = clean.split('_')
            if (parts.size >= 2) {
                val d = parts[0].split('-')
                val t = parts[1].split('-')
                if (d.size == 3 && t.size >= 2) {
                    return "${d[2]}.${d[1]}.${d[0]}" to "${t[0]}:${t[1]}"
                }
            }
            return clean to ""
        }

        private fun normalizeTrack(coords: List<Pair<Double, Double>>, maxPoints: Int): List<Pair<Float, Float>> {
            if (coords.size < 2) return emptyList()
            val step = max(1, coords.size / maxPoints)
            val sampled = ArrayList<Pair<Double, Double>>(min(coords.size, maxPoints + 2))
            var i = 0
            while (i < coords.size) {
                sampled.add(coords[i])
                i += step
            }
            if (sampled.last() != coords.last()) sampled.add(coords.last())

            var minLat = Double.MAX_VALUE; var maxLat = -Double.MAX_VALUE
            var minLon = Double.MAX_VALUE; var maxLon = -Double.MAX_VALUE
            for ((lat, lon) in sampled) {
                if (lat < minLat) minLat = lat
                if (lat > maxLat) maxLat = lat
                if (lon < minLon) minLon = lon
                if (lon > maxLon) maxLon = lon
            }
            val midLatRad = Math.toRadians((minLat + maxLat) / 2.0)
            val cosLat = cos(midLatRad).coerceAtLeast(0.1)
            val spanY = (maxLat - minLat).coerceAtLeast(1e-5)
            val spanX = ((maxLon - minLon) * cosLat).coerceAtLeast(1e-5)
            val span = max(spanX, spanY)
            val padX = (span - spanX) / 2.0
            val padY = (span - spanY) / 2.0

            return sampled.map { (lat, lon) ->
                val x = (((lon - minLon) * cosLat + padX) / span).toFloat().coerceIn(0f, 1f)
                val y = (1.0 - ((lat - minLat + padY) / span)).toFloat().coerceIn(0f, 1f)
                x to y
            }
        }

        private fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2.0 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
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
