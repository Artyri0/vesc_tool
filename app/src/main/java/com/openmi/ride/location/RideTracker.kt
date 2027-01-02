package com.openmi.ride.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import com.google.android.gms.location.*
import com.openmi.ride.vesc.VescValues
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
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
    val speedAvailable: Boolean = false,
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
    val hasEsc: Boolean = false,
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
    private val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _gps = MutableStateFlow(LiveGpsState())
    val gps: StateFlow<LiveGpsState> = _gps.asStateFlow()

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    val logRoot = File(context.getExternalFilesDir(null) ?: context.filesDir, "rides")
    private var log: RideLog? = null
    private val _lastSaved = MutableStateFlow<File?>(null)
    val lastSaved = _lastSaved.asStateFlow()
    private val _recordingError = MutableStateFlow(false)
    val recordingError = _recordingError.asStateFlow()
    private var screens = 0
    private val _points = MutableStateFlow<List<RidePoint>>(emptyList())
    val points: StateFlow<List<RidePoint>> = _points.asStateFlow()

    private val _summary = MutableStateFlow(RideSummary())
    val summary: StateFlow<RideSummary> = _summary.asStateFlow()

    private var trackingActive = false
    private var lastTelemetry = VescValues()
    private var hasTelemetry = false
    private var baseWh = -1f
    private var watchdogJob: Job? = null

    private val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
        .setMinUpdateIntervalMillis(500L)
        .setWaitForAccurateLocation(false)
        .build()

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            if (trackingActive) result.locations.forEach { onLocation(it) }
        }
    }

    private val nativeListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (trackingActive) onLocation(location)
        }
        @Deprecated("Deprecated in Android API")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    fun updateTelemetry(v: VescValues) {
        lastTelemetry = v
        hasTelemetry = v.timestampMs > 0L
        if (hasTelemetry) log?.telemetry(v)
    }

    fun showGps() {
        screens++
        startGps()
    }

    fun hideGps() {
        screens = (screens - 1).coerceAtLeast(0)
        stopGps()
    }

    @SuppressLint("MissingPermission")
    private fun startGps() {
        if (trackingActive) return
        var startedAny = false
        try {
            // Seed with last known location immediately so offline startup centers on real position
            seedLastKnownLocation()

            // Direct native GNSS listener (works offline without Google Play Services)
            locationManager?.let { lm ->
                if (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)) {
                    runCatching {
                        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, nativeListener, Looper.getMainLooper())
                        startedAny = true
                    }
                }
                if (runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
                    runCatching {
                        lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, nativeListener, Looper.getMainLooper())
                        startedAny = true
                    }
                }
            }

            // Also request FusedLocationProvider when available
            runCatching {
                fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
                    .addOnFailureListener { if (!startedAny) gpsFailed() }
                startedAny = true
            }

            if (startedAny) {
                trackingActive = true
                startSpeedWatchdog()
            } else {
                gpsFailed()
            }
        } catch (_: SecurityException) {
            gpsFailed()
        }
    }

    @SuppressLint("MissingPermission")
    private fun seedLastKnownLocation() {
        if (_gps.value.hasFix) return
        val best = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            runCatching { locationManager?.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }

        if (best != null) {
            applySeedLocation(best)
        } else {
            runCatching {
                fused.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null && !_gps.value.hasFix) applySeedLocation(loc)
                }
            }
        }
    }

    private fun applySeedLocation(loc: Location) {
        val acc = if (loc.hasAccuracy()) loc.accuracy else 100f
        _gps.value = _gps.value.copy(
            hasFix = true,
            lat = loc.latitude,
            lon = loc.longitude,
            accuracyM = acc,
            lastFixMs = SystemClock.elapsedRealtime()
        )
    }

    private fun gpsFailed() {
        trackingActive = false
        watchdogJob?.cancel()
        if (_recording.value) _recordingError.value = true
    }

    private fun stopGps() {
        if (!trackingActive || _recording.value || screens > 0) return
        runCatching { fused.removeLocationUpdates(callback) }
        runCatching { locationManager?.removeUpdates(nativeListener) }
        trackingActive = false
        watchdogJob?.cancel()
        _gps.value = _gps.value.copy(hasFix = false, speedAvailable = false, gpsSpeedKmh = 0f)
    }

    private fun startSpeedWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive) {
                delay(1000)
                val g = _gps.value
                if (g.hasFix && SystemClock.elapsedRealtime() - g.lastFixMs > 5000L) {
                    _gps.compareAndSet(g, g.copy(hasFix = false, speedAvailable = false, gpsSpeedKmh = 0f))
                }
            }
        }
    }

    /** Called only after the foreground service has acquired the location service type. */
    fun startRecording() {
        if (_recording.value) return
        clearTrack()
        _recordingError.value = false
        _lastSaved.value = null
        val newLog = RideLog.start(logRoot, scope) { _recordingError.value = true }
        log = newLog
        _recording.value = true
        startGps()
    }

    fun stopRecording(): Job? {
        val previous = log ?: return null
        log = null
        _recording.value = false
        stopGps()
        return previous.finish().apply {
            invokeOnCompletion {
                if (!_recordingError.value && !_recording.value) {
                    scope.launch(Dispatchers.IO) {
                        RideLog.publishToDocuments(context, previous.folder)
                        _lastSaved.value = previous.folder
                    }
                }
            }
        }
    }

    fun clearTrack() {
        if (_recording.value) return
        _points.value = emptyList()
        _summary.value = RideSummary()
        baseWh = -1f
    }

    private fun onLocation(loc: Location) {
        val now = SystemClock.elapsedRealtime()
        val fixTime = loc.elapsedRealtimeNanos / 1_000_000L
        if (now - fixTime > 5000L || fixTime <= _gps.value.lastFixMs) return
        val acc = if (loc.hasAccuracy()) loc.accuracy else 50f
        val prevG = _gps.value

        val validSpeed = loc.hasSpeed() && acc <= MAX_ACCURACY_M && loc.speed in 0f..28f
        var spdKmh = 0f
        if (validSpeed) {
            val raw = loc.speed * 3.6f
            spdKmh = if (raw < 0.8f) 0f else (0.65f * raw + 0.35f * prevG.gpsSpeedKmh)
        }

        val brg = if (loc.hasBearing() && spdKmh > 2.5f) loc.bearing else prevG.bearingDeg
        _gps.value = LiveGpsState(
            hasFix = acc <= 150f,
            speedAvailable = validSpeed,
            lat = loc.latitude,
            lon = loc.longitude,
            gpsSpeedKmh = spdKmh,
            bearingDeg = brg,
            accuracyM = acc,
            lastFixMs = fixTime
        )

        if (!_recording.value || acc > MAX_ACCURACY_M) {
            return
        }

        val stationary = hasTelemetry && lastTelemetry.speedKmh < 1.0f && spdKmh < 1.5f
        val currentList = _points.value
        if (stationary && currentList.isNotEmpty()) {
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
                return
            }
        }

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
            timestampMs = loc.time,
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

        log?.location(pt)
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
            hasEsc = list.any { it.vIn > 0f },
            pointCount = list.size
        )
    }

    fun loadCsvText(text: String): Boolean {
        if (_recording.value) return false
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (lines.size < 2) return false
        val sep = if (lines[0].contains(';')) ';' else ','
        val hdr = lines[0].split(sep).map { it.trim() }
        val iTime = hdr.indexOf("timestamp_ms")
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
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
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
                    timestampMs = cols.getOrNull(iTime)?.toLongOrNull() ?: idx.toLong(),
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
        if (loaded.isEmpty() || _recording.value) return false
        _points.value = loaded
        recomputeSummary(loaded)
        return true
    }
}
