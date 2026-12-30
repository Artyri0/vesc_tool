package com.openmi.ride.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.ui.theme.ExpressiveMotion
import com.openmi.ride.vesc.VescProtocol
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(vm: MainViewModel) {
    val connState by vm.ble.connectionState.collectAsStateWithLifecycle()
    val connName by vm.ble.connectedName.collectAsStateWithLifecycle()
    val devices by vm.ble.scannedDevices.collectAsStateWithLifecycle()
    val values by vm.ble.values.collectAsStateWithLifecycle()
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val dash by vm.ble.dash.collectAsStateWithLifecycle()
    val gps by vm.tracker.gps.collectAsStateWithLifecycle()

    var showScanSheet by remember { mutableStateOf(false) }

    val animSpeed by animateFloatAsState(
        targetValue = values.speedKmh.coerceIn(0f, 45f),
        animationSpec = ExpressiveMotion.spatialFast(),
        label = "speed"
    )
    val animPowerFrac by animateFloatAsState(
        targetValue = (abs(values.powerW) / 1100f).coerceIn(0f, 1f),
        animationSpec = ExpressiveMotion.spatialDefault(),
        label = "power"
    )

    val cs = MaterialTheme.colorScheme
    val battPct = if (bms.socPct > 0f) bms.socPct.toInt() else dash.batteryPct
    val whPerKm = if (values.distanceKm > 0.05f) values.wattHours / values.distanceKm else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top connection pill
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainer,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    if (connState == BleConnectionState.CONNECTED) {
                        vm.ble.disconnect()
                    } else {
                        showScanSheet = true
                        vm.ble.startScan()
                    }
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val dotColor by animateColorAsState(
                        when (connState) {
                            BleConnectionState.CONNECTED -> cs.primary
                            BleConnectionState.CONNECTING, BleConnectionState.SCANNING -> cs.tertiary
                            BleConnectionState.DISCONNECTED -> cs.outline
                        },
                        ExpressiveMotion.effectsFast(),
                        label = "dot"
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Column {
                        Text(
                            text = if (connState == BleConnectionState.CONNECTED) connName.ifBlank { "Xiaomi-VESC" } else "OpenMi Ride",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = when (connState) {
                                BleConnectionState.CONNECTED -> "Connected · ${VescProtocol.faultName(values.faultCode)}"
                                BleConnectionState.CONNECTING -> "Connecting..."
                                BleConnectionState.SCANNING -> "Scanning..."
                                BleConnectionState.DISCONNECTED -> "Tap to connect scooter"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (connState == BleConnectionState.CONNECTED) Icons.Rounded.BluetoothConnected else Icons.Rounded.BluetoothSearching,
                    contentDescription = null,
                    tint = if (connState == BleConnectionState.CONNECTED) cs.primary else cs.onSurfaceVariant
                )
            }
        }

        // Hero Instrument: Speed + Power Arc (the single bright moment on Dashboard)
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = cs.surfaceContainerHigh
                val arcColor = cs.primary
                Canvas(modifier = Modifier.size(216.dp)) {
                    val stroke = 14.dp.toPx()
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    val topLeft = Offset(stroke / 2f, stroke / 2f)
                    drawArc(
                        color = trackColor,
                        startAngle = 140f,
                        sweepAngle = 260f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = arcColor,
                        startAngle = 140f,
                        sweepAngle = 260f * animPowerFrac,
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
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cs.surfaceContainerHigh
                    ) {
                        Text(
                            text = if (gps.hasFix) {
                                String.format("GPS %.1f km/h · ±%.0f m", gps.gpsSpeedKmh, gps.accuracyM)
                            } else {
                                "GPS standby"
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Telemetry 2x2 Grid (quiet cards, tabular figures)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Battery",
                value = "$battPct%",
                sub = String.format("%.1f V · %.1f A", values.vIn, values.currentIn)
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Power",
                value = String.format("%.0f W", values.powerW),
                sub = String.format("Phase %.0f A · Duty %.0f%%", abs(values.currentMotor), abs(values.dutyNow) * 100f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Thermals",
                value = String.format("%.0f °C", values.tempMos),
                sub = String.format("Motor %.0f °C · BMS %.0f °C", values.tempMotor, bms.temp1C)
            )
            StatTile(
                modifier = Modifier.weight(1f),
                label = "Efficiency",
                value = String.format("%.1f Wh/km", whPerKm),
                sub = String.format("%.2f km · %.1f Wh", values.distanceKm, values.wattHours)
            )
        }

        // Mode indicator strip
        Surface(
            shape = RoundedCornerShape(20.dp),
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
                    val bg by animateColorAsState(
                        if (selected) cs.primaryContainer else cs.surfaceContainer,
                        ExpressiveMotion.spatialFast(),
                        label = "modeBg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
                        )
                    }
                }
            }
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
                    Text("Nearby BLE devices", style = MaterialTheme.typography.headlineSmall)
                    TextButton(onClick = { vm.ble.startScan() }) {
                        Text("Rescan")
                    }
                }
                if (devices.isEmpty()) {
                    Text(
                        "Looking for Xiaomi-VESC...",
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(devices) { d ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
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
                                    Column {
                                        Text(d.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            d.address,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontFamily = FontFamily.Monospace,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        "${d.rssi} dBm",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = FontFamily.Monospace,
                                        color = cs.primary
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun StatTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    sub: String
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.surfaceContainer,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )
            Text(
                sub,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
