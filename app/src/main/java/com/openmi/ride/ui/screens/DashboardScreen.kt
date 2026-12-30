package com.openmi.ride.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.ui.theme.tactilePressScale
import com.openmi.ride.vesc.VescProtocol
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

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
    val animCurrent by animateFloatAsState(
        targetValue = values.currentMotor.coerceIn(-60f, 60f),
        animationSpec = motion.fastSpatialSpec(),
        label = "current"
    )
    val animPower by animateFloatAsState(
        targetValue = values.powerW.coerceIn(-1000f, 1000f),
        animationSpec = motion.fastSpatialSpec(),
        label = "power"
    )
    val animDuty by animateFloatAsState(
        targetValue = (values.dutyNow * 100f).coerceIn(-100f, 100f),
        animationSpec = motion.fastSpatialSpec(),
        label = "duty"
    )
    val battPct = if (bms.socPct > 0f) bms.socPct else dash.batteryPct.toFloat()
    val animBatt by animateFloatAsState(
        targetValue = battPct.coerceIn(0f, 100f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "batt"
    )
    val animTempEsc by animateFloatAsState(
        targetValue = values.tempMos.coerceIn(0f, 80f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "tempEsc"
    )
    val animTempMotor by animateFloatAsState(
        targetValue = values.tempMotor.coerceIn(0f, 100f),
        animationSpec = motion.defaultSpatialSpec(),
        label = "tempMotor"
    )

    val avgWhKm = if (values.distanceKm > 0.05f) values.wattHours / values.distanceKm else 0f
    val instWhKm = if (values.speedKmh > 1.5f) (values.powerW / values.speedKmh).coerceIn(-50f, 50f) else 0f
    val animConsump by animateFloatAsState(
        targetValue = instWhKm,
        animationSpec = motion.defaultSpatialSpec(),
        label = "consump"
    )
    val estRangeKm = if (avgWhKm > 4f) (battPct / 100f * 280f) / avgWhKm else 0f
    val cookieShape = MaterialShapes.Cookie9Sided.toShape()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .padding(top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Compact M3 Expressive BLE Connection Bar
        val connInteraction = remember { MutableInteractionSource() }
        Surface(
            shape = RoundedCornerShape(24.dp),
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
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(cookieShape)
                            .background(
                                if (connState == BleConnectionState.CONNECTED) cs.primaryContainer
                                else cs.surfaceContainerHighest
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (connState == BleConnectionState.SCANNING || connState == BleConnectionState.CONNECTING) {
                            LoadingIndicator(modifier = Modifier.size(24.dp))
                        } else {
                            Icon(
                                imageVector = if (connState == BleConnectionState.CONNECTED)
                                    Icons.Rounded.BluetoothConnected else Icons.Outlined.BluetoothSearching,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = if (connState == BleConnectionState.CONNECTED) cs.onPrimaryContainer else cs.onSurfaceVariant
                            )
                        }
                    }

                    Column {
                        Text(
                            text = if (connState == BleConnectionState.CONNECTED)
                                connName.ifBlank { "Xiaomi-VESC" } else "OpenMi Ride",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurface
                        )
                        Text(
                            text = when (connState) {
                                BleConnectionState.CONNECTED -> "BLE · ${VescProtocol.faultName(values.faultCode)} · ${String.format("%.1f V", values.vIn)}"
                                BleConnectionState.CONNECTING -> "Connecting BLE NUS..."
                                BleConnectionState.SCANNING -> "Scanning..."
                                BleConnectionState.DISCONNECTED -> if (prefs.preferredName.isNotBlank())
                                    "Tap to connect ${prefs.preferredName}" else "Tap to scan & connect"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                // Compact Ride Mode indicator pill on the right
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (connState == BleConnectionState.DISCONNECTED && prefs.preferredMac.isNotBlank()) {
                        FilledTonalIconButton(
                            onClick = { vm.ble.connect(prefs.preferredMac, prefs.preferredName) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Rounded.Bolt, contentDescription = "Quick connect", modifier = Modifier.size(18.dp))
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = cs.primaryContainer
                    ) {
                        val modeLabel = when (dash.mode) {
                            1 -> "ECO"
                            2 -> "DRIVE"
                            else -> "SPORT"
                        }
                        Text(
                            text = modeLabel,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = cs.onPrimaryContainer
                        )
                    }
                }
            }
        }

        // 2. TOP ROW: CURRENT (A) · POWER (W) · DUTY (%)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                VescGaugeDial(
                    size = 114.dp,
                    title = "CURRENT",
                    valueText = String.format("%.0f", animCurrent),
                    unit = "A",
                    value = animCurrent,
                    minVal = -60f,
                    maxVal = 60f,
                    zeroCentered = true,
                    accentColor = cs.tertiary,
                    tickCount = 24
                )
                VescGaugeDial(
                    size = 114.dp,
                    title = "DUTY",
                    valueText = String.format("%.0f", animDuty),
                    unit = "%",
                    value = animDuty,
                    minVal = -100f,
                    maxVal = 100f,
                    zeroCentered = true,
                    accentColor = cs.secondary,
                    tickCount = 24
                )
            }
            // Overlapping center POWER dial (just like VESC Tool RT Data)
            VescGaugeDial(
                size = 128.dp,
                title = "POWER",
                valueText = String.format("%.0f", animPower),
                unit = "W",
                value = animPower,
                minVal = -1000f,
                maxVal = 1000f,
                zeroCentered = true,
                accentColor = cs.primary,
                tickCount = 20,
                elevated = true
            )
        }

        // 3. CENTER HERO: SPEED (km/h) + OVERLAPPING BATTERY (% & RANGE)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(226.dp)
        ) {
            // Large SPEED dial on the left
            VescGaugeDial(
                size = 220.dp,
                title = "SPEED",
                valueText = String.format("%.0f", animSpeed),
                unit = "KM/H",
                subText = if (gps.hasFix) String.format("GPS %.1f", gps.gpsSpeedKmh) else "GPS --",
                value = animSpeed,
                minVal = 0f,
                maxVal = 45f,
                zeroCentered = false,
                accentColor = cs.primary,
                tickCount = 36,
                largeTypography = true,
                modifier = Modifier.align(Alignment.CenterStart)
            )

            // Overlapping BATTERY dial on the right
            VescGaugeDial(
                size = 136.dp,
                title = "BATTERY",
                valueText = if (estRangeKm > 0.5f) String.format("%.0f", estRangeKm) else "∞",
                unit = "KM RANGE",
                subText = "${animBatt.toInt()}% · ${String.format("%.1fV", values.vIn)}",
                value = animBatt,
                minVal = 0f,
                maxVal = 100f,
                zeroCentered = false,
                accentColor = if (animBatt <= 20f) cs.error else Color(0xFF22C55E),
                tickCount = 20,
                elevated = true,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = (-2).dp, y = 4.dp)
            )
        }

        // 4. BOTTOM ROW: TEMP ESC (°C) · CONSUMP (Wh/km) · TEMP MOTOR (°C)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                VescGaugeDial(
                    size = 114.dp,
                    title = "TEMP ESC",
                    valueText = String.format("%.0f", animTempEsc),
                    unit = "°C",
                    value = animTempEsc,
                    minVal = 0f,
                    maxVal = 80f,
                    zeroCentered = false,
                    accentColor = if (animTempEsc > 60f) cs.error else cs.primary,
                    tickCount = 16
                )
                VescGaugeDial(
                    size = 114.dp,
                    title = "TEMP MOT",
                    valueText = String.format("%.0f", animTempMotor),
                    unit = "°C",
                    value = animTempMotor,
                    minVal = 0f,
                    maxVal = 100f,
                    zeroCentered = false,
                    accentColor = if (animTempMotor > 75f) cs.error else cs.tertiary,
                    tickCount = 16
                )
            }
            VescGaugeDial(
                size = 128.dp,
                title = "CONSUMP.",
                valueText = String.format("%.0f", animConsump),
                unit = "WH/KM",
                subText = String.format("AVG %.1f", avgWhKm),
                value = animConsump,
                minVal = -50f,
                maxVal = 50f,
                zeroCentered = true,
                accentColor = cs.primary,
                tickCount = 24,
                elevated = true
            )
        }

        // 5. ODOMETER · TRIP · UP-TIME Footer Bar
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = cs.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FooterStat("ODOMETER", String.format("%.1f km", values.distanceKm))
                FooterStat("TRIP", String.format("%.2f km", values.distanceKm))
                FooterStat(
                    "UP-TIME",
                    String.format("%02d:%02d:%02d", uptimeSec / 3600, (uptimeSec % 3600) / 60, uptimeSec % 60)
                )
            }
        }

        // 6. Quick VESC Tools Strip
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

/**
 * Precision VESC-style circular instrument gauge rendered in Material 3 Expressive style.
 */
@Composable
private fun VescGaugeDial(
    size: Dp,
    title: String,
    valueText: String,
    unit: String,
    value: Float,
    minVal: Float,
    maxVal: Float,
    zeroCentered: Boolean,
    accentColor: Color,
    tickCount: Int = 24,
    subText: String? = null,
    elevated: Boolean = false,
    largeTypography: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val bg = if (elevated) cs.surfaceContainerHighest else cs.surfaceContainerHigh
    val rimColor = cs.outlineVariant.copy(alpha = 0.65f)
    val tickColor = cs.onSurfaceVariant.copy(alpha = 0.42f)
    val majorTickColor = cs.onSurfaceVariant.copy(alpha = 0.85f)

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(1.5.dp, rimColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val cx = w / 2f
            val cy = h / 2f
            val radius = minOf(w, h) / 2f - 4.dp.toPx()

            val startAngle = 135f
            val sweepTotal = 270f
            val norm = ((value - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)

            // Active progress arc
            val strokeW = if (largeTypography) 6.dp.toPx() else 4.dp.toPx()
            val arcInset = strokeW / 2f + 4.dp.toPx()
            val arcTopLeft = Offset(arcInset, arcInset)
            val arcSize = Size(w - arcInset * 2f, h - arcInset * 2f)

            if (zeroCentered) {
                val midAngle = startAngle + sweepTotal / 2f
                val deltaSweep = (norm - 0.5f) * sweepTotal
                drawArc(
                    color = accentColor.copy(alpha = 0.85f),
                    startAngle = midAngle,
                    sweepAngle = deltaSweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            } else {
                drawArc(
                    color = accentColor.copy(alpha = 0.85f),
                    startAngle = startAngle,
                    sweepAngle = norm * sweepTotal,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            // Precision radial tick marks
            val outerR = radius - 1.dp.toPx()
            for (i in 0..tickCount) {
                val frac = i.toFloat() / tickCount
                val deg = startAngle + frac * sweepTotal
                val rad = deg * PI / 180.0
                val isMajor = i % 4 == 0
                val len = if (isMajor) {
                    if (largeTypography) 11.dp.toPx() else 7.dp.toPx()
                } else {
                    if (largeTypography) 6.dp.toPx() else 4.dp.toPx()
                }
                val innerR = outerR - len
                drawLine(
                    color = if (isMajor) majorTickColor else tickColor,
                    start = Offset(cx + (outerR * cos(rad)).toFloat(), cy + (outerR * sin(rad)).toFloat()),
                    end = Offset(cx + (innerR * cos(rad)).toFloat(), cy + (innerR * sin(rad)).toFloat()),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Needle triangle pointer at the active angle
            val needleDeg = startAngle + norm * sweepTotal
            val needleRad = needleDeg * PI / 180.0
            val tipR = outerR - (if (largeTypography) 24.dp.toPx() else 14.dp.toPx())
            val baseR = outerR - 1.dp.toPx()
            val halfSpread = 0.065
            val path = Path().apply {
                moveTo(cx + (tipR * cos(needleRad)).toFloat(), cy + (tipR * sin(needleRad)).toFloat())
                lineTo(cx + (baseR * cos(needleRad - halfSpread)).toFloat(), cy + (baseR * sin(needleRad - halfSpread)).toFloat())
                lineTo(cx + (baseR * cos(needleRad + halfSpread)).toFloat(), cy + (baseR * sin(needleRad + halfSpread)).toFloat())
                close()
            }
            drawPath(path = path, color = accentColor)
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp)
        ) {
            Text(
                text = title,
                fontSize = if (largeTypography) 12.sp else 9.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.6.sp,
                color = cs.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = valueText,
                fontSize = if (largeTypography) 48.sp else 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = cs.onSurface,
                maxLines = 1
            )
            Text(
                text = unit,
                fontSize = if (largeTypography) 12.sp else 9.sp,
                fontWeight = FontWeight.Medium,
                color = cs.onSurfaceVariant,
                maxLines = 1
            )
            if (subText != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subText,
                    fontSize = if (largeTypography) 11.sp else 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FooterStat(label: String, value: String) {
    val cs = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, letterSpacing = 0.8.sp, color = cs.onSurfaceVariant)
        Text(
            text = value,
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = cs.onSurface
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
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(16.dp),
                tint = if (active) cs.onErrorContainer else cs.primary
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) cs.onErrorContainer else cs.onSurface,
                maxLines = 1
            )
        }
    }
}
