package com.openmi.ride.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.ui.theme.tactilePressScale
import com.openmi.ride.vesc.VescProtocol
import kotlinx.coroutines.delay
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DashboardScreen(vm: MainViewModel) {
    val connState by vm.ble.connectionState.collectAsStateWithLifecycle()
    val connName by vm.ble.connectedName.collectAsStateWithLifecycle()
    val devices by vm.ble.scannedDevices.collectAsStateWithLifecycle()
    val values by vm.ble.values.collectAsStateWithLifecycle()
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val dash by vm.ble.dash.collectAsStateWithLifecycle()
    val gps by vm.tracker.gps.collectAsStateWithLifecycle()
    val recording by vm.tracker.recording.collectAsStateWithLifecycle()
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()

    var showScanSheet by remember { mutableStateOf(false) }
    var uptimeSec by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            uptimeSec = (System.currentTimeMillis() - vm.startTimeMs) / 1000L
            delay(1000)
        }
    }

    val motion = MaterialTheme.motionScheme
    val cs = MaterialTheme.colorScheme

    val animSpeed by animateFloatAsState(
        targetValue = values.speedKmh.coerceIn(0f, 45f),
        animationSpec = motion.fastSpatialSpec(),
        label = "speed"
    )
    val animPowerFrac by animateFloatAsState(
        targetValue = (abs(values.powerW) / 1100f).coerceIn(0f, 1f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "power"
    )
    val battPct = if (bms.socPct > 0f) bms.socPct else dash.batteryPct.toFloat()
    val animBattFrac by animateFloatAsState(
        targetValue = (battPct / 100f).coerceIn(0f, 1f),
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "batt"
    )

    val whPerKm = if (values.distanceKm > 0.05f) values.wattHours / values.distanceKm else 0f
    val estRangeKm = if (whPerKm > 4f) (battPct / 100f * 280f) / whPerKm else 0f
    val cookieShape = MaterialShapes.Cookie9Sided.toShape()
    val softBurstShape = MaterialShapes.SoftBurst.toShape()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Expressive Connection Header with MaterialShapes emblem + morphing LoadingIndicator
        val connInteraction = remember { MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .tactilePressScale(connInteraction)
                .clickable(interactionSource = connInteraction, indication = null) {
                    if (connState == BleConnectionState.CONNECTED) {
                        vm.ble.disconnect()
                    } else {
                        showScanSheet = true
                        vm.ble.startScan()
                    }
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(cookieShape)
                            .background(
                                if (connState == BleConnectionState.CONNECTED) cs.primaryContainer
                                else cs.surfaceContainerHighest
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (connState == BleConnectionState.SCANNING || connState == BleConnectionState.CONNECTING) {
                            LoadingIndicator(modifier = Modifier.size(30.dp))
                        } else {
                            Icon(
                                imageVector = if (connState == BleConnectionState.CONNECTED)
                                    Icons.Rounded.BluetoothConnected else Icons.Outlined.BluetoothSearching,
                                contentDescription = null,
                                tint = if (connState == BleConnectionState.CONNECTED) cs.onPrimaryContainer else cs.onSurfaceVariant
                            )
                        }
                    }

                    Column {
                        Text(
                            text = if (connState == BleConnectionState.CONNECTED)
                                connName.ifBlank { "Xiaomi-VESC" } else "OpenMi Ride",
                            style = MaterialTheme.typography.titleLarge,
                            color = cs.onSurface
                        )
                        Text(
                            text = when (connState) {
                                BleConnectionState.CONNECTED -> "Connected · ${VescProtocol.faultName(values.faultCode)}"
                                BleConnectionState.CONNECTING -> "Connecting BLE NUS..."
                                BleConnectionState.SCANNING -> "Scanning nearby..."
                                BleConnectionState.DISCONNECTED -> if (prefs.preferredName.isNotBlank())
                                    "Tap to connect ${prefs.preferredName}" else "Tap to scan & connect"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (connState == BleConnectionState.DISCONNECTED && prefs.preferredMac.isNotBlank()) {
                    FilledTonalIconButton(
                        onClick = { vm.ble.connect(prefs.preferredMac, prefs.preferredName) }
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = "Quick connect")
                    }
                }
            }
        }

        // 2. Hero Speed & Power Instrument framed by M3 Expressive SoftBurst shape
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = cs.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier.size(228.dp),
                    contentAlignment = Alignment.Center
                ) {
                    // Decorative M3 Expressive SoftBurst backdrop behind speed readout
                    Box(
                        modifier = Modifier
                            .size(164.dp)
                            .clip(softBurstShape)
                            .background(cs.primaryContainer.copy(alpha = 0.28f))
                    )

                    val trackCol = cs.surfaceContainerHighest
                    val arcCol = cs.primary
                    Canvas(modifier = Modifier.size(220.dp)) {
                        val stroke = 14.dp.toPx()
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        val topLeft = Offset(stroke / 2f, stroke / 2f)
                        drawArc(
                            color = trackCol,
                            startAngle = 135f,
                            sweepAngle = 270f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = arcCol,
                            startAngle = 135f,
                            sweepAngle = 270f * animPowerFrac,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = String.format("%.1f", animSpeed),
                            style = MaterialTheme.typography.displayLarge,
                            color = cs.onSurface
                        )
                        Text(
                            text = "km/h · ESC",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = CircleShape,
                            color = cs.surfaceContainerHigh
                        ) {
                            Text(
                                text = if (gps.hasFix) String.format("GPS %.1f km/h", gps.gpsSpeedKmh) else "GPS standby",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = cs.primary
                            )
                        }
                    }
                }

                // Expressive Wavy Battery Bar + Range
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Battery ${battPct.toInt()}% · ${String.format("%.1f V", values.vIn)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurface
                        )
                        Text(
                            text = if (estRangeKm > 0.5f) String.format("~%.1f km left", estRangeKm) else "Range --",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                    }
                    LinearWavyProgressIndicator(
                        progress = { animBattFrac },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // 3. Morphing Ride Mode Strip (Eco / Drive / Sport)
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1 to "Eco", 2 to "Drive", 3 to "Sport").forEach { (id, label) ->
                    val selected = dash.mode == id
                    val shape = rememberMorphingShape(selected = selected, restRadius = 18.dp, activeRadius = 12.dp)
                    val bg by animateColorAsState(
                        if (selected) cs.primaryContainer else cs.surfaceContainer,
                        motion.defaultEffectsSpec(),
                        label = "modeBg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(shape)
                            .background(bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. Full VESC RT Telemetry Grid (Current, Power, Duty, Temps, Consumption, Trip)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RtMetricCard(
                modifier = Modifier.weight(1f),
                title = "Power & Current",
                value = String.format("%.0f W", values.powerW),
                sub = String.format("Bat %.1f A · Ph %.0f A", values.currentIn, abs(values.currentMotor))
            )
            RtMetricCard(
                modifier = Modifier.weight(1f),
                title = "Duty & Consumption",
                value = String.format("%.1f Wh/km", whPerKm),
                sub = String.format("Duty %.0f%% · %.1f Wh", abs(values.dutyNow) * 100f, values.wattHours)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RtMetricCard(
                modifier = Modifier.weight(1f),
                title = "Thermals",
                value = String.format("%.0f °C", values.tempMos),
                sub = String.format("Motor %.0f °C · BMS %.0f °C", values.tempMotor, bms.temp1C)
            )
            RtMetricCard(
                modifier = Modifier.weight(1f),
                title = "Trip & Up-time",
                value = String.format("%.2f km", values.distanceKm),
                sub = String.format("%02d:%02d:%02d", uptimeSec / 3600, (uptimeSec % 3600) / 60, uptimeSec % 60)
            )
        }

        // 5. VESC Start Quick Tools (Backup, RT Log, Read Configs, Hall Status)
        Text(
            text = "Scooter Tools",
            style = MaterialTheme.typography.titleMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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

    if (showScanSheet) {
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
                if (devices.isEmpty()) {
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
                        items(devices) { d ->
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

@Composable
private fun RtMetricCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    sub: String
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = cs.onSurfaceVariant,
                maxLines = 1
            )
        }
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
    val shape = rememberMorphingShape(selected = active, restRadius = 20.dp, activeRadius = 12.dp)
    Surface(
        shape = shape,
        color = if (active) cs.errorContainer else cs.surfaceContainerHigh,
        modifier = modifier
            .tactilePressScale(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) cs.onErrorContainer else cs.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) cs.onErrorContainer else cs.onSurface,
                maxLines = 1
            )
        }
    }
}
