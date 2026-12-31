package com.openmi.ride.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.R
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.vesc.McConfPatch
import com.openmi.ride.vesc.SetupReadings
import com.openmi.ride.vesc.VescProtocol
import com.openmi.ride.vesc.VescValues
import java.util.Locale
import kotlin.math.abs

private fun Float?.display(decimals: Int = 1): String =
    if (this != null && isFinite()) String.format(Locale.getDefault(), "%.${decimals}f", this) else "—"

@Composable
internal fun DashboardScreen(vm: MainViewModel, clearance: Dp, onConnect: () -> Unit, onModes: () -> Unit) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val state by vm.ble.connectionState.collectAsStateWithLifecycle()
    val name by vm.ble.connectedName.collectAsStateWithLifecycle()
    val values by vm.ble.values.collectAsStateWithLifecycle()
    val dash by vm.ble.dash.collectAsStateWithLifecycle()
    val bms by vm.ble.bms.collectAsStateWithLifecycle()
    val mc by vm.ble.mcConf.collectAsStateWithLifecycle()
    val setup by vm.ble.setup.collectAsStateWithLifecycle()
    val gps by vm.tracker.gps.collectAsStateWithLifecycle()
    val trip by vm.tripKm.collectAsStateWithLifecycle()
    LifecycleStartEffect(vm.tracker) {
        vm.tracker.showGps()
        onStopOrDispose { vm.tracker.hideGps() }
    }

    val connected = state == BleConnectionState.CONNECTED
    val sample = values.takeIf { connected && it.timestampMs > 0 }
    val gpsSpeed = gps.gpsSpeedKmh.takeIf { gps.speedAvailable }
    val soc = bms.takeIf { it.cellsMv.isNotEmpty() }?.socPct ?: dash?.batteryPct?.toFloat()
    val average = sample?.averageWhKm()
    val range = if (setup != null && average != null && average > 4f) {
        setup?.remainingWh?.takeIf { it >= 0f }?.div(average)
    } else if (mc != null) estimateRange(soc, average, mc) else null
    val connection = when {
        !connected -> stringResource(R.string.disconnected)
        sample == null -> stringResource(R.string.waiting_esc)
        sample.faultCode != 0 -> VescProtocol.faultName(sample.faultCode)
        else -> name.ifBlank { stringResource(R.string.connected) }
    }

    DashboardContent(clearance, onConnect, onModes, connected, connection, dash?.mode, sample,
        mc, gpsSpeed, soc, range, setup, trip, prefs.signedSpeed, prefs.preferGps,
        onDisplay = { signed, preferGps -> vm.setSpeedDisplay(signed, preferGps) })
}

@Composable
internal fun DashboardContent(
    clearance: Dp, onConnect: () -> Unit, onModes: () -> Unit,
    connected: Boolean, connection: String, mode: Int?, sample: VescValues?,
    mc: McConfPatch?, gpsSpeed: Float?, soc: Float?, range: Float?, setup: SetupReadings?, trip: Float,
    signed: Boolean = true, preferGps: Boolean = false, onDisplay: (Boolean, Boolean) -> Unit = { _, _ -> }
) {
    var options by remember { mutableStateOf(false) }
    if (options) {
        AlertDialog(
            onDismissRequest = { options = false },
            title = { Text(stringResource(R.string.speedometer)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DisplayOption(stringResource(R.string.negative_speed), signed) { onDisplay(it, preferGps) }
                    DisplayOption(stringResource(R.string.prefer_gps), preferGps) { onDisplay(signed, it) }
                }
            },
            confirmButton = { TextButton(onClick = { options = false }) { Text(stringResource(R.string.close)) } }
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = clearance)) {
        val wide = maxWidth > maxHeight * 1.2f && maxWidth >= 480.dp
        val width = maxWidth - 12.dp
        val height = maxHeight
        val header: @Composable () -> Unit = {
            ConnectionRow(connected, connection, sample?.faultCode ?: 0, mode, onConnect, onModes)
        }
        val center: @Composable (Dp) -> Unit = { size ->
            SpeedAndBattery(size, sample, gpsSpeed, soc, range, signed, preferGps) { options = true }
        }
        if (wide) {
            // Two independent columns keep the full speed scale visible while riding in landscape.
            val left = minOf(width / 2.68f, (height - 8.dp) / 1.41f, 400.dp)
            val right = minOf((width - left * 1.3f - 8.dp) / 1.3f, height - 54.dp, 480.dp)
            Row(Modifier.fillMaxSize().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
                Column(Modifier.width(left * 1.30f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                    TopDials(left, sample, mc)
                    BottomDials(left, sample, mc)
                    TripFooter(left, setup, trip.takeIf { sample != null })
                }
                Column(Modifier.width(right * 1.30f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                    header()
                    center(right)
                }
            }
        } else {
            val size = minOf(width / 1.30f, ((height - 54.dp) / 2.47f).coerceAtLeast(205.dp), 440.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                header()
                TopDials(size, sample, mc)
                center(size)
                BottomDials(size, sample, mc)
                TripFooter(size, setup, trip.takeIf { sample != null })
            }
        }
    }
}

@Composable
private fun DisplayOption(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
        .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun ConnectionRow(
    connected: Boolean, connection: String, fault: Int, mode: Int?, onConnect: () -> Unit, onModes: () -> Unit
) {
    BoxWithConstraints(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 8.dp)) {
        val scale = LocalDensity.current.fontScale
        val narrow = maxWidth < 340.dp * scale
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onConnect).padding(horizontal = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (connected) Icons.Rounded.BluetoothConnected else Icons.Rounded.BluetoothDisabled,
                    stringResource(R.string.start), tint = Instruments.text, modifier = Modifier.size(20.dp))
                Text(if (narrow && !connected) stringResource(R.string.ble) else connection,
                    style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (fault != 0) MaterialTheme.colorScheme.error else Instruments.text)
            }
            ModeIndicator(mode, onModes, this@BoxWithConstraints.maxWidth < 255.dp * scale)
        }
    }
}

@Composable
private fun ModeIndicator(mode: Int?, onModes: () -> Unit, compact: Boolean) {
    val cs = MaterialTheme.colorScheme
    // The dash reports the selected mode. The terminal "mode" command edits limits only.
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(cs.surfaceContainer)
        .clickable(onClickLabel = stringResource(R.string.mode_limits), onClick = onModes)
        .heightIn(min = 48.dp).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        val modes = listOf(R.string.eco, R.string.drive, R.string.sport)
        if (compact) {
            Text(stringResource(modes.getOrNull((mode ?: 0) - 1) ?: R.string.mode),
                Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
        } else {
            modes.forEachIndexed { i, label ->
                val active = mode == i + 1
                val shape = rememberMorphingShape(active, restRadius = 20.dp, activeRadius = 12.dp)
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge,
                    color = if (active) cs.onPrimary else cs.onSurfaceVariant,
                    modifier = Modifier.background(if (active) cs.primary else cs.surfaceContainer, shape)
                        .padding(horizontal = 9.dp, vertical = 8.dp))
            }
        }
        Icon(Icons.Rounded.Tune, null, tint = cs.primary, modifier = Modifier.padding(end = 6.dp).size(16.dp))
    }
}

// Dimensions from VESC Tool mobile/RtDataSetup.qml. Only the free quadrants overlap.
@Composable
private fun TopDials(size: Dp, sample: VescValues?, mc: McConfPatch?) {
    val d = size * .55f
    val current = sample?.currentMotor
    val duty = sample?.dutyNow?.times(100f)
    val power = sample?.powerW
    Box(Modifier.size(size * 1.30f, d * 1.125f), contentAlignment = Alignment.Center) {
        Gauge(d, GaugeScale.current(mc), stringResource(R.string.current), "A", current, current.display(0),
            Modifier.offset(d * -.675f, d * .0625f), accent = Instruments.yellow, side = -1)
        Gauge(d, GaugeScale.duty, stringResource(R.string.duty), "%", duty, duty.display(0),
            Modifier.offset(d * .675f, d * .0625f), accent = Instruments.purple, side = 1)
        Gauge(d * 1.05f, GaugeScale.power(mc, sample?.vIn), stringResource(R.string.power), "W", power,
            power.display(0), Modifier.offset(y = d * -.0375f))
    }
}

private fun temperatureColor(value: Float?, limit: Float?) = when {
    value == null -> Instruments.blue
    limit != null && value >= limit -> Instruments.red
    value > 40f -> Instruments.orange
    else -> Instruments.blue
}

@Composable
private fun BottomDials(size: Dp, sample: VescValues?, mc: McConfPatch?) {
    val d = size * .55f
    val esc = sample?.tempMos
    val motor = sample?.tempMotor
    val instant = sample?.instantWhKm()
    Box(Modifier.size(size * 1.30f, d * 1.125f), contentAlignment = Alignment.Center) {
        Gauge(d, GaugeScale.temperature(mc?.tempFetEnd, false), stringResource(R.string.temp_esc),
            "°C", esc, esc.display(0), Modifier.offset(d * -.675f, d * -.0625f),
            accent = temperatureColor(esc, mc?.tempFetStart), side = -1)
        Gauge(d, GaugeScale.temperature(mc?.tempMotorEnd, true), stringResource(R.string.temp_motor),
            "°C", motor, motor.display(0), Modifier.offset(d * .675f, d * -.0625f),
            accent = temperatureColor(motor, mc?.tempMotorStart), side = 1)
        Gauge(d * 1.05f, GaugeScale.consumption, stringResource(R.string.consumption), "Wh/km",
            instant, instant.display(0), Modifier.offset(y = d * .0375f), average = sample?.averageWhKm().display())
    }
}

@Composable
private fun SpeedAndBattery(
    size: Dp, sample: VescValues?, gps: Float?, soc: Float?, range: Float?,
    signed: Boolean, preferGps: Boolean, onSettings: () -> Unit
) {
    val esc = sample?.let { if (signed && it.erpm < 0f) -it.speedKmh else it.speedKmh }
    val fromGps = gps != null && (preferGps || esc == null)
    val speed = if (fromGps) gps else esc
    val source = when { fromGps -> "GPS"; esc != null -> "ESC"; else -> null }
    var peak by remember { mutableFloatStateOf(0f) }
    val magnitude = abs(speed ?: 0f)
    if (magnitude > peak) SideEffect { peak = magnitude }
    val batteryAccent = when {
        soc == null || soc > 50f -> Instruments.green
        soc > 20f -> Instruments.orange
        else -> Instruments.red
    }
    Box(Modifier.size(size * 1.30f, size), contentAlignment = Alignment.Center) {
        Gauge(size, GaugeScale.speed(signed, maxOf(magnitude, peak)), stringResource(R.string.speed),
            "km/h", speed, speed.display(0), Modifier.offset(x = size * -.15f), source = source)
        Gauge(size * .55f, GaugeScale.battery, stringResource(R.string.battery),
            "%", soc, soc.display(0), Modifier.offset(x = size * .375f),
            accent = batteryAccent, range = range.display())
        Image(painterResource(R.drawable.vesc_mark), null, colorFilter = ColorFilter.tint(Instruments.text),
            modifier = Modifier.offset(size * .43f, size * -.4f).height(size * .05f).alpha(.45f))
        if (source != null) {
            DialText(if (fromGps) "GPS" else "GPS  ${gps.display()} km/h", size, .041f, -.323f, .415f)
        }
        val voltage = "${sample?.vIn.display()} V"
        DialText("―   $voltage   ―", size, .049f, .417f, .415f)
        IconButton(onClick = onSettings, modifier = Modifier.offset(size * -.525f, size * .375f)
            .size(maxOf(48.dp, size * .16f))) {
            Box(Modifier.size(size * .15f).background(Instruments.background, CircleShape)
                .border(size * .011f, Instruments.rim, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Settings, stringResource(R.string.speedometer), tint = Instruments.text,
                    modifier = Modifier.size(size * .09f))
            }
        }
    }
}

private val counterFont = FontFamily(Font(R.font.exan_regular))

@Composable
private fun TripFooter(size: Dp, setup: SetupReadings?, trip: Float?) {
    val seconds = setup?.uptimeMs?.div(1000)
    val uptime = if (seconds != null) String.format(Locale.ROOT, "%02d:%02d:%02d",
        seconds / 3600, seconds / 60 % 60, seconds % 60) else "—"
    val labels = listOf(R.string.odometer, R.string.trip, R.string.uptime)
    val numbers = listOf(setup?.odometerMeters?.div(1000f).display(), trip.display(), uptime)
    val density = LocalDensity.current
    Box(Modifier.size(size * 1.11f, size * .153f), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.fillMaxWidth().height(size * .093f).border(1.dp, Instruments.rim, RoundedCornerShape(5.dp)))
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) {},
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(label).uppercase(), color = Instruments.text,
                        style = TextStyle(fontSize = with(density) { (size * .032f).toSp() }))
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(numbers[i], color = Instruments.text, maxLines = 1,
                            style = TextStyle(fontFamily = counterFont,
                                fontSize = with(density) { (size * minOf(.055f, .45f / numbers[i].length)).toSp() }))
                    }
                }
            }
        }
    }
}
