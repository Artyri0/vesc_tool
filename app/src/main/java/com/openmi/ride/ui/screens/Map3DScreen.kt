package com.openmi.ride.ui.screens

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.RectF
import android.net.Uri
import android.util.Log
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.R
import com.openmi.ride.location.HeatMetric
import com.openmi.ride.location.RidePoint
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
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

private const val MAP_TAG = "OpenMiMap"
private const val LIBERTY = "https://tiles.openfreemap.org/styles/liberty"
private const val SRC_ROUTE = "openmi-route-src"
private const val LAYER_ROUTE_CASING = "openmi-route-casing"
private const val LAYER_ROUTE_CORE = "openmi-route-core"
private const val SRC_GPS = "openmi-gps-src"
private const val LAYER_GPS_HALO = "openmi-gps-halo"
private const val LAYER_GPS_DOT = "openmi-gps-dot"

@Composable
fun Map3DScreen(vm: MainViewModel, clearance: Dp) {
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

    var followGps by remember { mutableStateOf(points.isEmpty() || recording) }
    var hudVisible by rememberSaveable { mutableStateOf(true) }
    var mapLibre by remember { mutableStateOf<MapLibreMap?>(null) }
    // The effect must own the exact instance used as its key. Publishing the view
    // through mutable state in AndroidView.factory can dispose it on the next frame.
    var surfaceAttempt by remember { mutableIntStateOf(0) }
    val mapView = remember(context, lifecycleOwner, surfaceAttempt) {
        val options = MapLibreMapOptions.createFromAttributes(context).textureMode(true)
        MapView(context, options).apply { onCreate(null) }
    }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var waiting by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()
    var showJournal by rememberSaveable { mutableStateOf(false) }
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                        vm.tracker.loadCsvText(it.readText())
                    } == true
                }.getOrDefault(false)
            }
            if (loaded) followGps = false else vm.showToast("Could not load a GPS route")
        }
    }
    if (showJournal) {
        RideOptions(
            vm = vm,
            onDismiss = { showJournal = false },
            onMap = { followGps = false },
            onOpenCsv = {
                showJournal = false
                csvPicker.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
            }
        )
    }

    LifecycleStartEffect(vm.tracker) {
        vm.tracker.showGps()
        onStopOrDispose { vm.tracker.hideGps() }
    }

    val initialGps by rememberUpdatedState(gps)
    val initialTilt by rememberUpdatedState(tilt3D)
    DisposableEffect(lifecycleOwner, mapView) {
        val lifecycle = lifecycleOwner.lifecycle
        var alive = true
        var started = false
        var resumed = false
        // Lifecycle synchronizes new observers to the current state on registration.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    mapView.onStart()
                    started = true
                }
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    resumed = true
                }
                Lifecycle.Event.ON_PAUSE -> {
                    mapView.onPause()
                    resumed = false
                }
                Lifecycle.Event.ON_STOP -> {
                    mapView.onStop()
                    started = false
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        mapView.getMapAsync { map ->
            if (!alive) return@getMapAsync
            Log.d(MAP_TAG, "Map surface ready")
            map.uiSettings.isRotateGesturesEnabled = true
            map.uiSettings.isTiltGesturesEnabled = true
            map.uiSettings.isCompassEnabled = false
            map.cameraPosition = CameraPosition.Builder()
                .target(LatLng(initialGps.lat, initialGps.lon))
                .zoom(16.0)
                .tilt(if (initialTilt) 45.0 else 0.0)
                .build()
            map.addOnMoveListener(object : MapLibreMap.OnMoveListener {
                override fun onMoveBegin(detector: org.maplibre.android.gestures.MoveGestureDetector) {
                    followGps = false
                }
                override fun onMove(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
                override fun onMoveEnd(detector: org.maplibre.android.gestures.MoveGestureDetector) {}
            })
            map.addOnMapClickListener {
                hudVisible = !hudVisible
                true
            }
            mapLibre = map
        }
        onDispose {
            alive = false
            lifecycle.removeObserver(observer)
            loadedStyle = null
            mapLibre = null
            if (resumed) mapView.onPause()
            if (started) mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView, mapLibre) {
        if (mapLibre == null) {
            loadError = null
            waiting = true
            delay(10000)
            if (mapLibre == null) loadError = "Map renderer unavailable"
        }
    }

    // Read the bundled style through AssetManager. Its TileJSON, fonts and sprites
    // are absolute HTTPS URLs, so they do not require a base asset URI.
    LaunchedEffect(mapLibre, mapView, darkMap, retry) {
        val map = mapLibre ?: return@LaunchedEffect
        val view = mapView
        loadedStyle = null
        loadError = null
        waiting = true
        val builder = try {
            val offlineJson = withContext(Dispatchers.IO) {
                buildOfflineStyleJson(context, darkMap)
            }
            if (offlineJson != null) {
                Style.Builder().fromJson(offlineJson)
            } else if (darkMap) {
                val json = withContext(Dispatchers.IO) {
                    context.assets.open("styles/dark_3d.json").bufferedReader().use { it.readText() }
                }
                Style.Builder().fromJson(json)
            } else Style.Builder().fromUri(LIBERTY)
        } catch (e: IOException) {
            Log.e(MAP_TAG, "Cannot read map style", e)
            loadError = "Map style unavailable"
            return@LaunchedEffect
        }
        var failedToLoad = false
        val failed = MapView.OnDidFailLoadingMapListener { message ->
            Log.w(MAP_TAG, "Map load failed: $message")
            if (loadedStyle == null) {
                failedToLoad = true
                loadError = "Map unavailable"
            }
        }
        var active = true
        view.addOnDidFailLoadingMapListener(failed)
        try {
            map.setStyle(builder) { style ->
                if (active && style.isFullyLoaded) {
                    ensureOverlays(style)
                    loadedStyle = style
                    Log.d(MAP_TAG, "Style loaded, dark=$darkMap")
                }
            }
            // Style readiness alone does not tell us whether the remote tiles arrived.
            // Probe once at startup, excluding our own GPS and route features.
            var attempts = 0
            var baseLayers: Array<String>? = null
            while (true) {
                delay(if (attempts < 8) 1500L else 5000L)
                val style = loadedStyle
                if (style != null && style.isFullyLoaded && view.width > 0 && view.height > 0) {
                    val layers = baseLayers ?: style.layers.asSequence()
                        .filter { it !is org.maplibre.android.style.layers.BackgroundLayer }
                        .map { it.id }.filterNot { it.startsWith("openmi-") }.toList().toTypedArray().also { baseLayers = it }
                    val area = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
                    // Keep the normal probe small. Expand only when the center is empty.
                    if (attempts == 0) area.inset(view.width * 0.35f, view.height * 0.35f)
                    if (layers.isNotEmpty() && map.queryRenderedFeatures(area, *layers).isNotEmpty()) {
                        waiting = false
                        loadError = null
                        Log.i(MAP_TAG, "Base map features rendered, dark=$darkMap")
                        break
                    }
                }
                attempts++
                if (attempts == 8 && loadError == null) {
                    Log.w(MAP_TAG, "No visible base features after 12s, dark=$darkMap")
                    loadError = "No map detail visible"
                }
                if (failedToLoad || attempts >= 12) break
            }
        } finally {
            active = false
            view.removeOnDidFailLoadingMapListener(failed)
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
    LaunchedEffect(points, metric, loadedStyle) {
        val style = loadedStyle ?: return@LaunchedEffect
        if (style.isFullyLoaded) {
            updateRouteLayer(style, points, metric)
        }
    }

    // Frame a saved ride once. GPS updates and manual panning must not reset the camera.
    val routePadding = with(LocalDensity.current) { 54.dp.roundToPx() }
    LaunchedEffect(points, loadedStyle, recording, followGps) {
        val map = mapLibre ?: return@LaunchedEffect
        if (recording || followGps || points.isEmpty() || loadedStyle == null) return@LaunchedEffect
        val first = points.first()
        val camera = if (points.size == 1) {
            CameraUpdateFactory.newLatLngZoom(LatLng(first.lat, first.lon), 16.5)
        } else {
            val bounds = LatLngBounds.Builder()
            points.forEach { bounds.include(LatLng(it.lat, it.lon)) }
            CameraUpdateFactory.newLatLngBounds(bounds.build(), routePadding)
        }
        map.moveCamera(camera)
    }

    // Update live GPS dot and follow camera
    LaunchedEffect(gps.lat, gps.lon, gps.hasFix, followGps, loadedStyle) {
        val map = mapLibre ?: return@LaunchedEffect
        val style = loadedStyle ?: return@LaunchedEffect
        if (style.isFullyLoaded && gps.hasFix) {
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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val font = LocalDensity.current.fontScale
        val short = maxHeight - clearance < 560.dp
        val controls = if (short) 60.dp else 0.dp
        val compact = maxWidth - controls < 360.dp * font
        val tiny = maxWidth - controls < 300.dp * font
        key(mapView) {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { mapView })
        }

        // Top overlay: metric chips + live satellite GPS speed card
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp + controls, top = 10.dp)
        ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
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
                        .then(if (compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HeatMetric.entries.forEach { m ->
                        val selected = metric == m
                        Box(
                            modifier = (if (compact) Modifier.widthIn(min = 68.dp * font) else Modifier.weight(1f))
                                .heightIn(min = 48.dp)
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
                            text = if (gps.speedAvailable) String.format("%.1f", gps.gpsSpeedKmh) else "—",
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
                            text = if (values.timestampMs > 0) String.format("ESC %.1f", values.speedKmh) else "ESC —",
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
        }

        if (loadError != null) {
            Surface(
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp, end = 74.dp),
                shape = RoundedCornerShape(20.dp), color = cs.surfaceContainerHigh
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(loadError.orEmpty(), style = MaterialTheme.typography.titleMedium)
                    Row {
                        TextButton(onClick = { if (mapLibre == null) surfaceAttempt++ else retry++ }) { Text("Retry") }
                        TextButton(onClick = { vm.toggleDarkMap() }) {
                            Text(if (darkMap) "Try Liberty" else "Try dark")
                        }
                    }
                }
            }
        } else if (waiting) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(32.dp))
        }

        // Right floating map controls
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp, bottom = clearance)
        ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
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
            if (!recording && points.isNotEmpty()) {
                MapIconBtn(
                    label = "Clr",
                    active = false,
                    onClick = { vm.tracker.clearTrack() }
                )
            }
        }
        }

        // Bottom telemetry & record dock (sits cleanly above floating toolbar)
        AnimatedVisibility(
            visible = hudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp + controls, bottom = clearance)
        ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer.copy(alpha = 0.94f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = if (short) 6.dp else 14.dp),
                verticalArrangement = Arrangement.spacedBy(if (short) 4.dp else 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().then(
                        if (compact) Modifier.horizontalScroll(rememberScrollState()) else Modifier
                    ),
                    horizontalArrangement = if (compact) Arrangement.spacedBy(14.dp) else Arrangement.SpaceBetween
                ) {
                    val measured = summary.pointCount > 0
                    MapStat("Distance", if (measured) String.format("%.2f km", summary.distanceKm) else "—")
                    MapStat("Economy", if (summary.hasEsc && summary.distanceKm > .02f)
                        String.format("%.1f Wh/km", summary.avgWhPerKm) else "—")
                    MapStat("Peak", if (measured) String.format("%.1f km/h", summary.maxSpeedKmh) else "—")
                    MapStat("MOSFET", if (summary.hasEsc) String.format("%.0f °C", summary.maxTempMos) else "—")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { vm.record() },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (recording) cs.error else cs.primary
                        )
                    ) {
                        if (!tiny) Icon(
                            if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        if (!tiny) Spacer(Modifier.width(6.dp))
                        Text(if (recording && tiny) "Stop" else if (recording) "Stop (${summary.pointCount})" else "Record")
                    }

                    FilledTonalButton(
                        enabled = !recording,
                        onClick = { showJournal = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 6.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (!tiny) Icon(Icons.Rounded.Route, contentDescription = null, modifier = Modifier.size(18.dp))
                        if (!tiny) Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ride_options))
                    }
                }
            }
        }
        }
    }
}

private fun findOfflineMapsDir(context: Context): Pair<File, File>? {
    val candidates = listOfNotNull(
        context.getExternalFilesDir("maps"),
        File(context.filesDir, "maps")
    )
    for (dir in candidates) {
        if (!dir.isDirectory) continue
        val preferred = File(dir, "ukraine.mbtiles")
        if (preferred.isFile && preferred.length() > 1024L) return dir to preferred
        val any = dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".mbtiles", ignoreCase = true) && it.length() > 1024L }
        if (any != null) return dir to any
    }
    return null
}

private fun buildOfflineStyleJson(context: Context, darkMap: Boolean): String? {
    val (mapsDir, mbtilesFile) = findOfflineMapsDir(context) ?: return null
    val assetPath = if (darkMap) "styles/dark_3d.json" else "styles/liberty.json"
    val raw = context.assets.open(assetPath).bufferedReader().use { it.readText() }
    val root = JSONObject(raw)

    val sources = root.optJSONObject("sources")
    if (sources != null) {
        sources.remove("ne2_shaded")
        val omt = sources.optJSONObject("openmaptiles")
        if (omt != null) {
            omt.put("url", "mbtiles://${mbtilesFile.absolutePath}")
            omt.remove("tiles")
        }
    }

    val layers = root.optJSONArray("layers")
    if (layers != null) {
        val filtered = JSONArray()
        for (i in 0 until layers.length()) {
            val layer = layers.optJSONObject(i) ?: continue
            if (layer.optString("source") == "ne2_shaded") continue
            filtered.put(layer)
        }
        root.put("layers", filtered)
    }

    val spriteBase = File(mapsDir, "sprites/ofm")
    if (File(mapsDir, "sprites/ofm.json").isFile) {
        root.put("sprite", "file://${spriteBase.absolutePath}")
    } else {
        root.remove("sprite")
    }

    val fontsDir = File(mapsDir, "fonts")
    if (fontsDir.isDirectory) {
        root.put("glyphs", "file://${fontsDir.absolutePath}/{fontstack}/{range}.pbf")
    }

    Log.i(MAP_TAG, "Using offline MBTiles map: ${mbtilesFile.absolutePath} (dark=$darkMap)")
    return root.toString()
}

@Composable
private fun MapIconBtn(label: String, active: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) cs.primaryContainer else cs.surfaceContainer.copy(alpha = 0.92f),
        tonalElevation = 2.dp,
        modifier = Modifier
            .size(48.dp)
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
