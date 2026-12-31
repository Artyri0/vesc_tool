package com.openmi.ride.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.BluetoothSearching
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.ui.theme.tactilePressScale
import com.openmi.ride.vesc.VescProtocol
import com.openmi.ride.vesc.VescValues
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

private fun Float?.display(pattern: String = "%.1f"): String =
    if (this != null && isFinite()) String.format(pattern, this) else "—"

@Composable
fun DashboardScreen(vm: MainViewModel, clearance: Dp) {
    val state by vm.ble.connectionState.collectAsStateWithLifecycle()
    val values by vm.ble.values.collectAsStateWithLifecycle()
    val connected = state == BleConnectionState.CONNECTED
    val sample = values.takeIf { connected && it.timestampMs > 0L }
    LaunchedEffect(vm) { vm.tracker.startGps() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 680.dp
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 1000.dp).fillMaxWidth()
                .padding(bottom = clearance)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ConnectionBar(vm, state, sample?.faultCode)
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Speedometer(vm, sample?.speedKmh)
                        BatteryBand(vm, sample)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Telemetry(vm, sample)
                        RideTools(vm)
                    }
                }
            } else {
                Speedometer(vm, sample?.speedKmh)
                BatteryBand(vm, sample)
                Telemetry(vm, sample)
                RideTools(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ConnectionBar(vm: MainViewModel, state: BleConnectionState, fault: Int?) {
    val name by vm.ble.connectedName.collectAsStateWithLifecycle()
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    var showScanSheet by remember { mutableStateOf(false) }
    val connected = state == BleConnectionState.CONNECTED
    val busy = state == BleConnectionState.CONNECTING || state == BleConnectionState.SCANNING
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (connected) name.ifBlank { "Xiaomi-VESC" } else "OpenMi Ride",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (state) {
                    BleConnectionState.CONNECTED -> fault?.let { "BLE · ${VescProtocol.faultName(it)}" } ?: "Waiting for ESC"
                    BleConnectionState.CONNECTING -> "Connecting…"
                    BleConnectionState.SCANNING -> "Scanning…"
                    BleConnectionState.DISCONNECTED -> prefs.preferredName.ifBlank { "Bluetooth disconnected" }
                },
                style = MaterialTheme.typography.labelMedium, maxLines = 2,
                color = if (fault != null && fault != 0) cs.error else cs.onSurfaceVariant
            )
        }
        if (state == BleConnectionState.DISCONNECTED && prefs.preferredMac.isNotBlank()) {
            FilledTonalIconButton(onClick = { vm.ble.connect(prefs.preferredMac, prefs.preferredName) }) {
                Icon(Icons.Rounded.Bolt, contentDescription = "Connect preferred device")
            }
        }
        Button(
            onClick = {
                if (connected || busy) vm.ble.disconnect() else {
                    showScanSheet = true
                    vm.ble.startScan()
                }
            },
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            colors = if (connected) ButtonDefaults.filledTonalButtonColors() else ButtonDefaults.buttonColors()
        ) {
            if (busy) LoadingIndicator(Modifier.size(20.dp)) else Icon(
                if (connected) Icons.Rounded.BluetoothConnected else Icons.AutoMirrored.Outlined.BluetoothSearching,
                contentDescription = null, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(if (connected) "Disconnect" else if (busy) "Cancel" else "Connect")
        }
    }
    if (showScanSheet) {
        val devices by vm.ble.scannedDevices.collectAsStateWithLifecycle()
        DisposableEffect(vm) { onDispose { vm.ble.stopScan() } }
        ModalBottomSheet(onDismissRequest = {
            showScanSheet = false
            vm.ble.stopScan()
        }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Connect VESC BLE", style = MaterialTheme.typography.headlineSmall)
                    FilledTonalButton(onClick = { vm.ble.startScan() }) { Text("Scan") }
                }
                if (devices.isEmpty() && !busy) {
                    Text("No devices found. Check Bluetooth and scan again.")
                } else if (devices.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoadingIndicator(modifier = Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("Searching for Xiaomi-VESC...", color = cs.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devices, key = { it.address }, contentType = { "device" }) { d ->
                            val isPref = prefs.preferredMac == d.address
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = cs.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showScanSheet = false
                                        vm.ble.connect(d.address, d.name)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(d.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${d.address} · ${d.rssi} dBm",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { vm.setPreferredDevice(d.address, d.name) }) {
                                        Icon(
                                            imageVector = if (isPref) Icons.Rounded.Star else Icons.Outlined.StarOutline,
                                            contentDescription = "Preferred",
                                            tint = if (isPref) cs.primary else cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Speedometer(vm: MainViewModel, speed: Float?) {
    val gps by vm.tracker.gps.collectAsStateWithLifecycle()
    val dash by vm.ble.dash.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val gpsSpeed = gps.gpsSpeedKmh.takeIf { gps.hasFix }
    val showingGps = speed == null && gpsSpeed != null
    val primarySpeed = speed ?: gpsSpeed
    val progress = animateFloatAsState(
        SpeedScale.fraction(primarySpeed ?: 0f), motion.fastSpatialSpec(), label = "speedArc"
    )
    val mode = when {
        speed == null -> "Speed"
        dash.mode == 1 -> "Eco"
        dash.mode == 2 -> "Drive"
        else -> "Sport"
    }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge.copy(
        color = cs.onSurfaceVariant, fontWeight = FontWeight.SemiBold
    )
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.widthIn(max = 380.dp).fillMaxWidth().aspectRatio(1.25f)
                .drawWithCache {
                    val w = size.width
                    val origin = Offset(w / 2f, w / 2f)
                    val radius = w * 0.458f
                    val topLeft = origin - Offset(radius, radius)
                    val diameter = Size(radius * 2, radius * 2)
                    val stroke = Stroke(w * 0.034f, cap = StrokeCap.Round)
                    fun radial(angle: Float): Offset {
                        val rad = Math.toRadians(angle.toDouble())
                        return Offset(cos(rad).toFloat(), sin(rad).toFloat())
                    }
                    val directions = (0..SpeedScale.maximum step 2).map { radial(SpeedScale.angle(it.toFloat())) }
                    val labels = (0..SpeedScale.maximum step 10).map { value ->
                        val layout = measurer.measure(value.toString(), labelStyle.copy(fontSize = (w * 0.041f).toSp()))
                        val location = origin + directions[value / 2] * (w * 0.332f)
                        layout to location - Offset(layout.size.width / 2f, layout.size.height / 2f)
                    }
                    onDrawBehind {
                        drawArc(cs.surfaceContainerHighest, SpeedScale.start, SpeedScale.sweep, false,
                            topLeft, diameter, style = stroke)
                        val sweep = progress.value.coerceIn(0f, 1f) * SpeedScale.sweep
                        if (sweep > 0f) {
                            drawArc(cs.primary, SpeedScale.start, sweep, false, topLeft, diameter, style = stroke)
                        }
                        directions.forEachIndexed { i, direction ->
                            val major = i % 5 == 0
                            drawLine(
                                if (major) cs.onSurfaceVariant else cs.outline,
                                origin + direction * (w * 0.416f),
                                origin + direction * (w * if (major) 0.382f else 0.401f),
                                if (major) 2.dp.toPx() else 1.dp.toPx(), StrokeCap.Round
                            )
                        }
                        labels.forEach { (layout, location) -> drawText(layout, topLeft = location) }
                        val tip = origin + radial(SpeedScale.start + sweep) * radius
                        drawCircle(cs.surface, w * 0.032f, tip)
                        drawCircle(cs.primary, w * 0.025f, tip)
                        drawCircle(cs.onPrimary, w * 0.009f, tip)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            // Proportional dial text stays between the ticks, even at large system font scales.
            val diameter = maxWidth.value
            val density = LocalDensity.current
            fun dialSp(ratio: Float) = with(density) { (diameter * ratio).dp.toSp() }
            val digits = primarySpeed.display(if (primarySpeed != null && primarySpeed >= 99.95f) "%.0f" else "%.1f")
            val digitSize = dialSp(if (digits.length > 4) 0.154f else 0.214f)
            Text(
                text = mode.uppercase(), modifier = Modifier.offset(y = maxWidth * -0.105f),
                style = MaterialTheme.typography.labelLarge,
                fontSize = dialSp(0.041f), lineHeight = dialSp(0.054f),
                letterSpacing = dialSp(0.006f), color = cs.primary, fontWeight = FontWeight.Bold
            )
            Text(
                text = digits, modifier = Modifier.offset(y = maxWidth * 0.056f),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Bold, fontSize = digitSize, lineHeight = digitSize,
                letterSpacing = dialSp(-0.008f), maxLines = 1, color = cs.onSurface
            )
            Text(
                if (showingGps) "GPS · km/h" else "ESC · km/h", modifier = Modifier.offset(y = maxWidth * 0.206f),
                style = MaterialTheme.typography.titleMedium,
                fontSize = dialSp(0.045f), lineHeight = dialSp(0.054f), color = cs.onSurfaceVariant
            )
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(if (showingGps) Icons.Rounded.Speed else Icons.Rounded.MyLocation, contentDescription = null, tint = cs.primary, modifier = Modifier.size(18.dp))
                Text(if (showingGps) "ESC  — km/h" else "GPS  ${gpsSpeed.display()} km/h",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BatteryBand(vm: MainViewModel, sample: VescValues?) {
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val dash by vm.ble.dash.collectAsStateWithLifecycle()
    val config by vm.ble.mcConf.collectAsStateWithLifecycle()
    val soc = sample?.let { if (bms.socPct > 0f) bms.socPct else dash.batteryPct.toFloat() }
    val range = estimateRange(soc, sample?.averageWhKm(), config)
    val level = animateFloatAsState((soc ?: 0f) / 100f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "soc")
    val cs = MaterialTheme.colorScheme
    val accent = if (soc != null && soc <= 20f) cs.error else cs.primary
    Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Metric("Battery", soc.display("%.0f") + "%", accent)
                Metric("Est. range", range.display() + " km")
                Metric("Voltage", sample?.vIn.display() + " V")
            }
            Spacer(Modifier.height(12.dp))
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val gap = 3.dp.toPx()
                val segment = (size.width - 9 * gap) / 10f
                val filled = level.value.coerceIn(0f, 1f) * 10f
                for (i in 0 until 10) {
                    val x = i * (segment + gap)
                    val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                    drawRoundRect(cs.outlineVariant, Offset(x, 0f), Size(segment, size.height), radius)
                    val fraction = (filled - i).coerceIn(0f, 1f)
                    if (fraction > 0f) drawRoundRect(accent, Offset(x, 0f), Size(segment * fraction, size.height), radius)
                }
            }
        }
    }
}

@Composable
private fun Telemetry(vm: MainViewModel, sample: VescValues?) {
    val cs = MaterialTheme.colorScheme
    val config by vm.ble.mcConf.collectAsStateWithLifecycle()
    val trip by vm.tripKm.collectAsStateWithLifecycle()
    val current = sample?.currentMotor
    val power = sample?.powerW
    val duty = sample?.dutyNow?.times(100f)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Metric("Current · A", current.display(), level = signedLevel(current ?: 0f, 60f))
            Metric("Power · W", power.display("%.0f"), cs.primary, level = signedLevel(power ?: 0f, 1500f))
            Metric("Duty · %", duty.display(), level = signedLevel(duty ?: 0f, 100f))
        }
        HorizontalDivider(color = cs.outlineVariant)
        Row {
            Metric("ESC temp", sample?.tempMos.display() + " °C",
                if ((sample?.tempMos ?: 0f) >= (config?.tempFetStart ?: 65f)) cs.error else cs.onSurface)
            Metric("Use · Wh/km", sample?.instantWhKm().display())
            Metric("Motor temp", sample?.tempMotor.display() + " °C",
                if ((sample?.tempMotor ?: 0f) >= (config?.tempMotorStart ?: 85f)) cs.error else cs.onSurface)
        }
        Text("Average  ${sample?.averageWhKm().display()} Wh/km", Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
        HorizontalDivider(color = cs.outlineVariant)
        Row {
            Metric("Odometer · km", sample?.distanceKm.display())
            Metric("Trip · km", trip.display("%.2f"))
            Uptime(vm.startTimeMs)
        }
    }
}

@Composable
private fun RowScope.Uptime(start: Long) {
    val seconds by produceState(0L, start) {
        while (true) {
            value = ((System.currentTimeMillis() - start) / 1000L).coerceAtLeast(0)
            delay(1000)
        }
    }
    Metric("Uptime", String.format("%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.Metric(
    label: String, reading: String, color: Color = MaterialTheme.colorScheme.onSurface, level: Float? = null
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center)
        Text(reading, color = color, textAlign = TextAlign.Center,
            style = (if (level == null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall)
                .copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold))
        if (level != null) {
            val progress = animateFloatAsState(level, MaterialTheme.motionScheme.fastSpatialSpec(), label = label)
            Canvas(Modifier.fillMaxWidth().padding(top = 6.dp).height(12.dp)) {
                val width = 5.dp.toPx()
                val half = (size.width - width) / 2f
                val offset = progress.value.coerceIn(-1f, 1f) * half
                drawLine(cs.surfaceContainerHighest, center - Offset(half, 0f), center + Offset(half, 0f), width, StrokeCap.Round)
                if (offset != 0f) {
                    drawLine(if (offset < 0f) cs.tertiary else cs.primary, center, center + Offset(offset, 0f), width, StrokeCap.Round)
                }
                drawLine(cs.onSurface, Offset(center.x, 0f), Offset(center.x, size.height), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun RideTools(vm: MainViewModel) {
    val recording by vm.tracker.recording.collectAsStateWithLifecycle()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuickToolTile(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Save,
            label = "Backup Cfg",
            active = false,
            onClick = { vm.backupConfigsToLocal() }
        )
        QuickToolTile(
            modifier = Modifier.weight(1f),
            icon = if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
            label = if (recording) "Stop Log" else "RT Log",
            active = recording,
            onClick = {
                val f = vm.tracker.toggleRecording()
                vm.showToast(if (f != null) "Saved ${f.name}" else "RT GPS Logging started")
            }
        )
        QuickToolTile(
            modifier = Modifier.weight(1f),
            icon = Icons.Rounded.Refresh,
            label = "Sync Cfg",
            active = false,
            onClick = {
                vm.ble.requestMcConf()
                vm.ble.requestAppConf()
                vm.ble.sendTerminalCmd("mode")
                vm.showToast("Reading MCCONF & APPCONF")
            }
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun QuickToolTile(
    modifier: Modifier = Modifier,
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val shape = rememberMorphingShape(selected = active, restRadius = 18.dp, activeRadius = 12.dp)
    Surface(
        shape = shape,
        color = if (active) cs.errorContainer else cs.surfaceContainerHigh,
        modifier = modifier
            .tactilePressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = if (active) cs.onErrorContainer else cs.primary
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) cs.onErrorContainer else cs.onSurface,
                textAlign = TextAlign.Center
            )
        }
    }
}
