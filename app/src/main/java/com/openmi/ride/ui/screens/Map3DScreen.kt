package com.openmi.ride.ui.screens

import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.location.HeatMetric
import com.openmi.ride.location.RidePoint
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val SRC_ROUTE = "openmi-route-src"
private const val LAYER_ROUTE_CASING = "openmi-route-casing"
private const val LAYER_ROUTE_CORE = "openmi-route-core"
private const val SRC_GPS = "openmi-gps-src"
private const val LAYER_GPS_HALO = "openmi-gps-halo"
private const val LAYER_GPS_DOT = "openmi-gps-dot"

@Composable
fun Map3DScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val gps by vm.tracker.gps.collectAsStateWithLifecycle()
    val recording by vm.tracker.recording.collectAsStateWithLifecycle()
    val points by vm.tracker.points.collectAsStateWithLifecycle()
    val summary by vm.tracker.summary.collectAsStateWithLifecycle()
    val values by vm.ble.values.collectAsStateWithLifecycle()
    val metric by vm.heatMetric.collectAsStateWithLifecycle()
    val darkMap by vm.darkMap.collectAsStateWithLifecycle()
    val tilt3D by vm.tilt3D.collectAsStateWithLifecycle()

    var followGps by remember { mutableStateOf(true) }
    var mapLibre by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapView by remember { mutableStateOf<MapView?>(null) }
    var styleReady by remember { mutableStateOf(false) }

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()?.let { text ->
                if (vm.tracker.loadCsvText(text)) {
                    followGps = false
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.tracker.startGps()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val mv = mapView
        if (mv == null) {
            onDispose { }
        } else {
            var started = false
            var resumed = false
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                mv.onStart()
                started = true
            }
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                mv.onResume()
                resumed = true
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> if (!started) {
                        mv.onStart(); started = true
                    }
                    Lifecycle.Event.ON_RESUME -> if (!resumed) {
                        mv.onResume(); resumed = true
                    }
                    Lifecycle.Event.ON_PAUSE -> if (resumed) {
                        mv.onPause(); resumed = false
                    }
                    Lifecycle.Event.ON_STOP -> if (started) {
                        mv.onStop(); started = false
                    }
                    else -> {}
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                styleReady = false
                mapLibre = null
                if (resumed) mv.onPause()
                if (started) mv.onStop()
                mv.onDestroy()
            }
        }
    }

    // Switch MapLibre style (3D Dark / OpenFreeMap Liberty)
    LaunchedEffect(darkMap, mapLibre) {
        val map = mapLibre ?: return@LaunchedEffect
        styleReady = false
        val styleUrl = if (darkMap) {
            "asset://styles/dark_3d.json"
        } else {
            "https://tiles.openfreemap.org/styles/liberty"
        }
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            if (!style.isFullyLoaded) return@setStyle
            ensureOverlays(style)
            styleReady = true
            updateRouteLayer(style, points, metric)
            if (gps.hasFix) updateGpsDot(style, gps.lat, gps.lon)
        }
    }

    // Update 3D tilt smoothly
    LaunchedEffect(tilt3D, mapLibre) {
        val map = mapLibre ?: return@LaunchedEffect
        val pos = CameraPosition.Builder(map.cameraPosition)
            .tilt(if (tilt3D) 45.0 else 0.0)
            .build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(pos), 350)
    }

    // Update heatmap GeoJSON whenever points or metric changes
    LaunchedEffect(points, metric, styleReady) {
        val style = mapLibre?.style ?: return@LaunchedEffect
        if (styleReady && style.isFullyLoaded) {
            updateRouteLayer(style, points, metric)
        }
    }

    // Update live GPS dot and follow camera
    LaunchedEffect(gps.lat, gps.lon, gps.hasFix, followGps, styleReady) {
        val map = mapLibre ?: return@LaunchedEffect
        val style = map.style
        if (styleReady && style != null && style.isFullyLoaded && gps.hasFix) {
            updateGpsDot(style, gps.lat, gps.lon)
            if (followGps) {
                val cam = CameraPosition.Builder(map.cameraPosition)
                    .target(LatLng(gps.lat, gps.lon))
                    .zoom(maxOf(map.cameraPosition.zoom, 16.5))
                    .tilt(if (tilt3D) 45.0 else 0.0)
                    .build()
                map.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 500)
            }
        }
    }

    val cs = MaterialTheme.colorScheme

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                MapLibre.getInstance(ctx)
                val opts = MapLibreMapOptions.createFromAttributes(ctx).textureMode(true)
                MapView(ctx, opts).apply {
                    onCreate(null)
                    getMapAsync { map ->
                        map.uiSettings.isRotateGesturesEnabled = true
                        map.uiSettings.isTiltGesturesEnabled = true
                        map.uiSettings.isCompassEnabled = false
                        map.cameraPosition = CameraPosition.Builder()
                            .target(LatLng(gps.lat, gps.lon))
                            .zoom(16.0)
                            .tilt(if (tilt3D) 45.0 else 0.0)
                            .build()
                        map.addOnMoveListener(object : MapLibreMap.OnMoveListener {
                            override fun onMoveBegin(detector: org.maplibre.android.gestures.MoveGestureDetector) {
                                followGps = false
                            }
                            override fun onMove(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
                            override fun onMoveEnd(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
                        })
                        mapLibre = map
                    }
                    mapView = this
                }
            }
        )

        // Top overlay: metric chips + live satellite GPS speed card
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer.copy(alpha = 0.92f),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeatMetric.entries.forEach { m ->
                        val selected = metric == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (selected) cs.primaryContainer else Color.Transparent)
                                .clickable { vm.setHeatMetric(m) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = m.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Live GPS Satellite Speed + ESC comparison badge
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cs.surfaceContainer.copy(alpha = 0.92f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = String.format("%.1f", gps.gpsSpeedKmh),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurface
                        )
                        Column {
                            Text("km/h", fontSize = 10.sp, color = cs.onSurfaceVariant)
                            Text("GPS", fontSize = 10.sp, color = cs.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(26.dp)
                            .background(cs.outlineVariant)
                    )
                    Column {
                        Text(
                            text = String.format("ESC %.1f", values.speedKmh),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (recording) cs.error else if (gps.hasFix) Color(0xFF10B981) else cs.outline)
                            )
                            Text(
                                text = if (gps.hasFix) "±${gps.accuracyM.toInt()} m" else "No fix",
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Right floating map controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MapIconBtn(
                label = if (tilt3D) "3D" else "2D",
                active = tilt3D,
                onClick = { vm.toggleTilt3D() }
            )
            MapIconBtn(
                label = if (darkMap) "Dark" else "Light",
                active = false,
                onClick = { vm.toggleDarkMap() }
            )
            MapIconBtn(
                label = "GPS",
                active = followGps,
                onClick = {
                    followGps = true
                    if (gps.hasFix) {
                        mapLibre?.animateCamera(
                            CameraUpdateFactory.newLatLngZoom(LatLng(gps.lat, gps.lon), 17.0),
                            400
                        )
                    }
                }
            )
            MapIconBtn(
                label = "N",
                active = false,
                onClick = {
                    mapLibre?.let { m ->
                        val cam = CameraPosition.Builder(m.cameraPosition).bearing(0.0).build()
                        m.animateCamera(CameraUpdateFactory.newCameraPosition(cam), 350)
                    }
                }
            )
            if (points.isNotEmpty()) {
                MapIconBtn(
                    label = "Clr",
                    active = false,
                    onClick = { vm.tracker.clearTrack() }
                )
            }
        }

        // Bottom telemetry & record dock (sits cleanly above floating toolbar)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer.copy(alpha = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 84.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MapStat("Distance", String.format("%.2f km", summary.distanceKm))
                    MapStat("Economy", String.format("%.1f Wh/km", summary.avgWhPerKm))
                    MapStat("Peak", String.format("%.1f km/h", summary.maxSpeedKmh))
                    MapStat("MOSFET", String.format("%.0f °C", summary.maxTempMos))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { vm.tracker.toggleRecording() },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording) cs.error else cs.primary
                        )
                    ) {
                        Icon(
                            if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (recording) "Stop (${summary.pointCount})" else "Record")
                    }

                    FilledTonalButton(
                        onClick = { csvPicker.launch(arrayOf("text/*", "application/octet-stream", "*/*")) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open CSV")
                    }
                }
            }
        }
    }
}

@Composable
private fun MapIconBtn(label: String, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) cs.primaryContainer else cs.surfaceContainer.copy(alpha = 0.92f),
        tonalElevation = 2.dp,
        modifier = Modifier
            .size(width = 48.dp, height = 40.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) cs.onPrimaryContainer else cs.onSurface
            )
        }
    }
}

@Composable
private fun MapStat(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column {
        Text(label, fontSize = 11.sp, color = cs.onSurfaceVariant)
        Text(value, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium, color = cs.onSurface)
    }
}

private fun ensureOverlays(style: Style) {
    if (style.getSource(SRC_ROUTE) == null) {
        style.addSource(GeoJsonSource(SRC_ROUTE))
        style.addLayer(
            LineLayer(LAYER_ROUTE_CASING, SRC_ROUTE).withProperties(
                lineColor(AndroidColor.argb(170, 0, 0, 0)),
                lineWidth(9f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
        style.addLayer(
            LineLayer(LAYER_ROUTE_CORE, SRC_ROUTE).withProperties(
                lineColor(Expression.get("color")),
                lineWidth(5.5f),
                lineCap(Property.LINE_CAP_ROUND),
                lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
    }
    if (style.getSource(SRC_GPS) == null) {
        style.addSource(GeoJsonSource(SRC_GPS))
        style.addLayer(
            CircleLayer(LAYER_GPS_HALO, SRC_GPS).withProperties(
                circleRadius(14f),
                circleColor(AndroidColor.argb(60, 59, 130, 246))
            )
        )
        style.addLayer(
            CircleLayer(LAYER_GPS_DOT, SRC_GPS).withProperties(
                circleRadius(7f),
                circleColor(AndroidColor.rgb(59, 130, 246)),
                circleStrokeWidth(2.5f),
                circleStrokeColor(AndroidColor.WHITE)
            )
        )
    }
}

private fun updateGpsDot(style: Style, lat: Double, lon: Double) {
    val src = style.getSourceAs<GeoJsonSource>(SRC_GPS) ?: return
    src.setGeoJson(Point.fromLngLat(lon, lat))
}

private fun updateRouteLayer(style: Style, points: List<RidePoint>, metric: HeatMetric) {
    val src = style.getSourceAs<GeoJsonSource>(SRC_ROUTE) ?: return
    if (points.size < 2) {
        src.setGeoJson(FeatureCollection.fromFeatures(emptyArray()))
        return
    }
    val features = ArrayList<Feature>(points.size - 1)
    for (i in 0 until points.lastIndex) {
        val a = points[i]
        val b = points[i + 1]
        val norm = metricNorm(a, metric)
        val hex = heatHex(norm)
        val feat = Feature.fromGeometry(
            LineString.fromLngLats(
                listOf(Point.fromLngLat(a.lon, a.lat), Point.fromLngLat(b.lon, b.lat))
            )
        )
        feat.addStringProperty("color", hex)
        features.add(feat)
    }
    src.setGeoJson(FeatureCollection.fromFeatures(features))
}

private fun metricNorm(pt: RidePoint, m: HeatMetric): Float = when (m) {
    HeatMetric.SPEED -> (maxOf(pt.escSpeedKmh, pt.gpsSpeedKmh) / 32f).coerceIn(0f, 1f)
    HeatMetric.POWER -> (pt.powerW / 1100f).coerceIn(0f, 1f)
    HeatMetric.CURRENT -> (pt.currentIn / 30f).coerceIn(0f, 1f)
    HeatMetric.TMOS -> ((pt.tempMos - 20f) / 45f).coerceIn(0f, 1f)
    HeatMetric.WH_KM -> ((pt.whPerKm - 5f) / 35f).coerceIn(0f, 1f)
}

private fun heatHex(t: Float): String = when {
    t < 0.30f -> "#2196F3"
    t < 0.58f -> "#4CAF50"
    t < 0.82f -> "#FFC107"
    else -> "#F44336"
}
