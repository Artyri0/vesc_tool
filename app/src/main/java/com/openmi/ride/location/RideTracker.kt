package com.openmi.ride.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import com.google.android.gms.location.*
import com.openmi.ride.vesc.VescValues
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class HeatMetric(val label: String, val unit: String, val minLabel: String, val maxLabel: String) {
    SPEED("Speed", "km/h", "0", "32+"),
    POWER("Power", "W", "0", "1100+"),
    CURRENT("Current", "A", "0", "30+"),
    TMOS("MOSFET", "°C", "20", "65+"),
    WH_KM("Wh/km", "Wh/km", "5", "40+")
}

data class RidePoint(
    val timestampMs: Long,
    val lat: Double,
    val lon: Double,
    val gpsSpeedKmh: Float,
    val escSpeedKmh: Float,
    val vIn: Float,
    val currentIn: Float,
    val powerW: Float,
    val tempMos: Float,
    val whUsed: Float,
    val distM: Float,
    val whPerKm: Float
)

data class LiveGpsState(
    val hasFix: Boolean = false,
    val lat: Double = 50.4501,
    val lon: Double = 30.5234,
    val gpsSpeedKmh: Float = 0f,
    val bearingDeg: Float = 0f,
    val accuracyM: Float = 0f,
    val lastFixMs: Long = 0L
)

data class RideSummary(
    val distanceKm: Float = 0f,
    val energyWh: Float = 0f,
    val avgWhPerKm: Float = 0f,
    val maxSpeedKmh: Float = 0f,
    val maxPowerW: Float = 0f,
    val maxTempMos: Float = 0f,
    val pointCount: Int = 0
)

class RideTracker(private val context: Context) {
    companion object {
        private const val MAX_ACCURACY_M = 45f
        private const val MIN_STEP_M = 3f
        private const val MAX_JUMP_M = 100f
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val fused = LocationServices.getFusedLocationProviderClient(context)

    private val _gps = MutableStateFlow(LiveGpsState())
    val gps: StateFlow<LiveGpsState> = _gps.asStateFlow()

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val _points = MutableStateFlow<List<RidePoint>>(emptyList())
    val points: StateFlow<List<RidePoint>> = _points.asStateFlow()

    private val _summary = MutableStateFlow(RideSummary())
    val summary: StateFlow<RideSummary> = _summary.asStateFlow()

    private var trackingActive = false
    private var lastTelemetry = VescValues()
    private var hasTelemetry = false
    private var baseWh = -1f
    private var lastLocation: Location? = null
    private var watchdogJob: Job? = null

    private val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
        .setMinUpdateIntervalMillis(500L)
        .setMinUpdateDistanceMeters(1.5f)
        .setWaitForAccurateLocation(false)
        .build()

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            onLocation(loc)
        }
    }

    fun updateTelemetry(v: VescValues) {
        lastTelemetry = v
        hasTelemetry = true
    }

    @SuppressLint("MissingPermission")
    fun startGps() {
        if (trackingActive) return
        try {
            fused.lastLocation.addOnSuccessListener { loc ->
                if (loc != null && !_gps.value.hasFix) onLocation(loc)
            }
            fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
            trackingActive = true
            startSpeedWatchdog()
        } catch (_: Exception) {}
    }

    fun stopGps() {
        if (!trackingActive || _recording.value) return
        try {
            fused.removeLocationUpdates(callback)
        } catch (_: Exception) {}
        trackingActive = false
        watchdogJob?.cancel()
    }

    private fun startSpeedWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(1000)
                val g = _gps.value
                if (g.hasFix && g.gpsSpeedKmh > 0f && (System.currentTimeMillis() - g.lastFixMs) > 4000L) {
                    _gps.value = g.copy(gpsSpeedKmh = 0f)
                }
            }
        }
    }

    fun toggleRecording(): File? {
        return if (!_recording.value) {
            baseWh = -1f
            _points.value = emptyList()
            _summary.value = RideSummary()
            startGps()
            _recording.value = true
            null
        } else {
            _recording.value = false
            exportCsv()
        }
    }

    fun clearTrack() {
        _points.value = emptyList()
        _summary.value = RideSummary()
        baseWh = -1f
    }

    private fun onLocation(loc: Location) {
        val now = System.currentTimeMillis()
        val acc = if (loc.hasAccuracy()) loc.accuracy else 50f
        val prevG = _gps.value

        var spdKmh = prevG.gpsSpeedKmh
        if (loc.hasSpeed() && acc <= MAX_ACCURACY_M && loc.speed in 0f..28f) {
            val raw = loc.speed * 3.6f
            spdKmh = if (raw < 0.8f) 0f else (0.65f * raw + 0.35f * prevG.gpsSpeedKmh)
        } else if (acc > MAX_ACCURACY_M) {
            spdKmh = 0f
        }

        val brg = if (loc.hasBearing() && spdKmh > 2.5f) loc.bearing else prevG.bearingDeg
        _gps.value = LiveGpsState(
            hasFix = true,
            lat = loc.latitude,
            lon = loc.longitude,
            gpsSpeedKmh = spdKmh,
            bearingDeg = brg,
            accuracyM = acc,
            lastFixMs = now
        )

        if (!_recording.value || acc > MAX_ACCURACY_M) {
            lastLocation = loc
            return
        }

        val stationary = hasTelemetry && lastTelemetry.speedKmh < 1.0f && spdKmh < 1.5f
        val currentList = _points.value
        if (stationary && currentList.isNotEmpty()) {
            lastLocation = loc
            return
        }

        var segDist = 0f
        if (currentList.isNotEmpty()) {
            val prevLoc = Location("").apply {
                latitude = currentList.last().lat
                longitude = currentList.last().lon
            }
            segDist = prevLoc.distanceTo(loc)
            if (segDist < MIN_STEP_M || segDist > MAX_JUMP_M) {
                lastLocation = loc
                return
            }
        }
        lastLocation = loc

        if (hasTelemetry && baseWh < 0f) baseWh = lastTelemetry.wattHours
        val whUsed = if (hasTelemetry) (lastTelemetry.wattHours - baseWh).coerceAtLeast(0f) else 0f
        val distM = if (currentList.isEmpty()) 0f else (currentList.last().distM + segDist)

        var localWhKm = 0f
        for (i in currentList.lastIndex downTo 0) {
            val dM = distM - currentList[i].distM
            if (dM >= 40f) {
                localWhKm = ((whUsed - currentList[i].whUsed) / (dM / 1000f)).coerceIn(0f, 60f)
                break
            }
        }

        val pt = RidePoint(
            timestampMs = now,
            lat = loc.latitude,
            lon = loc.longitude,
            gpsSpeedKmh = spdKmh,
            escSpeedKmh = if (hasTelemetry) lastTelemetry.speedKmh else spdKmh,
            vIn = lastTelemetry.vIn,
            currentIn = lastTelemetry.currentIn,
            powerW = lastTelemetry.powerW.coerceAtLeast(0f),
            tempMos = lastTelemetry.tempMos,
            whUsed = whUsed,
            distM = distM,
            whPerKm = localWhKm
        )

        val updated = currentList + pt
        _points.value = updated
        recomputeSummary(updated)
    }

    private fun recomputeSummary(list: List<RidePoint>) {
        if (list.isEmpty()) {
            _summary.value = RideSummary()
            return
        }
        val distKm = list.last().distM / 1000f
        val wh = list.last().whUsed
        _summary.value = RideSummary(
            distanceKm = distKm,
            energyWh = wh,
            avgWhPerKm = if (distKm > 0.02f) wh / distKm else 0f,
            maxSpeedKmh = list.maxOf { maxOf(it.escSpeedKmh, it.gpsSpeedKmh) },
            maxPowerW = list.maxOf { it.powerW },
            maxTempMos = list.maxOf { it.tempMos },
            pointCount = list.size
        )
    }

    fun exportCsv(): File? {
        val list = _points.value
        if (list.isEmpty()) return null
        val dir = File(context.getExternalFilesDir(null), "rides").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val file = File(dir, "openmi_$stamp.csv")
        file.bufferedWriter().use { w ->
            w.write("ms_today;input_voltage;temp_mos_max;current_in;watt_hours_used;speed_meters_per_sec;gnss_lat;gnss_lon;gnss_gVel\n")
            for (p in list) {
                w.write(
                    String.format(
                        Locale.US,
                        "%d;%.2f;%.1f;%.2f;%.3f;%.3f;%.7f;%.7f;%.3f\n",
                        p.timestampMs % 86_400_000L,
                        p.vIn, p.tempMos, p.currentIn, p.whUsed,
                        p.escSpeedKmh / 3.6f, p.lat, p.lon, p.gpsSpeedKmh / 3.6f
                    )
                )
            }
        }
        return file
    }

    fun loadCsvText(text: String): Boolean {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.size < 2) return false
        val sep = if (lines[0].contains(';')) ';' else ','
        val hdr = lines[0].split(sep).map { it.trim() }
        val iLat = hdr.indexOf("gnss_lat")
        val iLon = hdr.indexOf("gnss_lon")
        if (iLat < 0 || iLon < 0) return false
        val iVin = hdr.indexOf("input_voltage")
        val iTMos = hdr.indexOf("temp_mos_max")
        val iIIn = hdr.indexOf("current_in")
        val iWh = hdr.indexOf("watt_hours_used")
        val iSpd = hdr.indexOf("speed_meters_per_sec")
        val iGVel = hdr.indexOf("gnss_gVel")

        val loaded = ArrayList<RidePoint>(lines.size)
        var bWh = -1f
        var distM = 0f
        var prevLat = 0.0
        var prevLon = 0.0
        var hasPrev = false

        for (idx in 1 until lines.size) {
            val cols = lines[idx].split(sep)
            if (cols.size <= maxOf(iLat, iLon)) continue
            val lat = cols[iLat].toDoubleOrNull() ?: continue
            val lon = cols[iLon].toDoubleOrNull() ?: continue
            if (abs(lat) < 0.0001 && abs(lon) < 0.0001) continue

            if (hasPrev) {
                val res = FloatArray(1)
                Location.distanceBetween(prevLat, prevLon, lat, lon, res)
                if (res[0] < 1.5f) continue
                if (res[0] < 500f) distM += res[0]
            }
            hasPrev = true
            prevLat = lat
            prevLon = lon

            fun colF(i: Int) = if (i in cols.indices) (cols[i].toFloatOrNull() ?: 0f) else 0f
            val vIn = colF(iVin)
            val iIn = colF(iIIn)
            val wh = colF(iWh)
            if (bWh < 0f) bWh = wh
            val whUsed = (wh - bWh).coerceAtLeast(0f)

            var whKm = 0f
            for (k in loaded.lastIndex downTo 0) {
                val dM = distM - loaded[k].distM
                if (dM >= 40f) {
                    whKm = ((whUsed - loaded[k].whUsed) / (dM / 1000f)).coerceIn(0f, 60f)
                    break
                }
            }

            loaded.add(
                RidePoint(
                    timestampMs = idx.toLong(),
                    lat = lat,
                    lon = lon,
                    gpsSpeedKmh = abs(colF(iGVel)) * 3.6f,
                    escSpeedKmh = abs(colF(iSpd)) * 3.6f,
                    vIn = vIn,
                    currentIn = iIn,
                    powerW = (vIn * iIn).coerceAtLeast(0f),
                    tempMos = colF(iTMos),
                    whUsed = whUsed,
                    distM = distM,
                    whPerKm = whKm
                )
            )
        }
        if (loaded.isEmpty()) return false
        _points.value = loaded
        recomputeSummary(loaded)
        return true
    }
}
