package com.openmi.ride.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.data.RideProfile
import com.openmi.ride.data.ThemeMode
import com.openmi.ride.ui.theme.AccentPreset
import com.openmi.ride.ui.theme.rememberMorphingShape
import kotlin.math.roundToInt

private enum class ConfigSection(val label: String) {
    OPENMI("OpenMi"),
    MOTOR("Motor Cfg"),
    APP("App Cfg"),
    PROFILES("Profiles"),
    SYSTEM("FW & Style")
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConfigScreen(vm: MainViewModel) {
    var section by remember { mutableStateOf(ConfigSection.OPENMI) }
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        // Expressive shape-morphing horizontal section pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ConfigSection.entries.forEach { sec ->
                val selected = section == sec
                val shape = rememberMorphingShape(selected = selected, restRadius = 20.dp, activeRadius = 12.dp)
                val bg by animateColorAsState(
                    if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
                    motion.defaultEffectsSpec(),
                    label = "secBg"
                )
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(shape)
                        .background(bg)
                        .clickable { section = sec }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = sec.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        AnimatedContent(
            targetState = section,
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            label = "cfgSection"
        ) { active ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (active) {
                    ConfigSection.OPENMI -> OpenMiSection(vm)
                    ConfigSection.MOTOR -> MotorCfgSection(vm)
                    ConfigSection.APP -> AppCfgSection(vm)
                    ConfigSection.PROFILES -> ProfilesSection(vm)
                    ConfigSection.SYSTEM -> SystemFwThemeSection(vm)
                }
            }
        }
    }
}

@Composable
private fun OpenMiSection(vm: MainViewModel) {
    val openMi by vm.ble.openMi.collectAsStateWithLifecycle()
    var draft by remember(openMi) { mutableStateOf(openMi) }
    val cs = MaterialTheme.colorScheme

    ConfigCard("Ride Modes (Speed & Battery Amps)") {
        SliderRow("Eco speed", "${draft.ecoKmh} km/h", draft.ecoKmh.toFloat(), 5f..35f) {
            draft = draft.copy(ecoKmh = it.roundToInt())
        }
        SliderRow("Eco current", "${draft.ecoAmp} A", draft.ecoAmp.toFloat(), 5f..30f) {
            draft = draft.copy(ecoAmp = it.roundToInt())
        }
        SliderRow("Drive speed", "${draft.driveKmh} km/h", draft.driveKmh.toFloat(), 10f..40f) {
            draft = draft.copy(driveKmh = it.roundToInt())
        }
        SliderRow("Drive current", "${draft.driveAmp} A", draft.driveAmp.toFloat(), 8f..32f) {
            draft = draft.copy(driveAmp = it.roundToInt())
        }
        SliderRow("Sport current", "${draft.sportAmp} A", draft.sportAmp.toFloat(), 10f..35f) {
            draft = draft.copy(sportAmp = it.roundToInt())
        }
    }

    ConfigCard("Kickstart & Cruise Control") {
        SliderRow("Kickstart min speed", "${draft.kickstartKmh} km/h", draft.kickstartKmh.toFloat(), 0f..8f) {
            draft = draft.copy(kickstartKmh = it.roundToInt())
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Off", 1 to "Time", 2 to "Double-Tap").forEach { (id, lbl) ->
                val sel = draft.cruiseMode == id
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (sel) cs.primaryContainer else cs.surfaceContainerHighest)
                        .clickable { draft = draft.copy(cruiseMode = id) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                }
            }
        }
        SliderRow("Cruise delay", "${draft.cruiseDelaySec} s", draft.cruiseDelaySec.toFloat(), 1f..8f) {
            draft = draft.copy(cruiseDelaySec = it.roundToInt())
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Beep on cruise engage", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = draft.cruiseBeep, onCheckedChange = { draft = draft.copy(cruiseBeep = it) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(
                onClick = { vm.ble.sendTerminalCmd("mode") },
                modifier = Modifier.weight(1f),
                shape = CircleShape
            ) { Text("Read") }
            Button(
                onClick = {
                    vm.ble.saveOpenMiSettings(draft)
                    vm.showToast("OpenMi saved to Flash")
                },
                modifier = Modifier.weight(1f),
                shape = CircleShape
            ) { Text("Save Flash") }
        }
    }
}

@Composable
private fun MotorCfgSection(vm: MainViewModel) {
    val mcConf by vm.ble.mcConf.collectAsStateWithLifecycle()
    var draft by remember(mcConf) { mutableStateOf(mcConf) }
    val cs = MaterialTheme.colorScheme

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(onClick = { vm.ble.requestMcConf() }, modifier = Modifier.weight(1f), shape = CircleShape) {
            Text("Read MCCONF")
        }
        Button(
            onClick = {
                draft?.let {
                    vm.ble.writeMcConf(it)
                    vm.showToast("MCCONF written to Flash")
                }
            },
            enabled = draft != null,
            modifier = Modifier.weight(1f),
            shape = CircleShape
        ) { Text("Write MCCONF") }
    }

    val mc = draft
    if (mc == null) {
        ConfigCard("Motor Configuration (484 B)") {
            Text("Connect scooter and tap Read MCCONF to edit all live parameters safely.", color = cs.onSurfaceVariant)
        }
        return
    }

    ConfigCard("Current & Duty Limits") {
        SliderRow("Motor phase max", "${mc.motorCurrentMax.roundToInt()} A", mc.motorCurrentMax, 15f..65f) {
            draft = mc.copy(motorCurrentMax = it.roundToInt().toFloat())
        }
        SliderRow("Motor brake max", "${mc.motorCurrentMin.roundToInt()} A", mc.motorCurrentMin, -55f..-10f) {
            draft = mc.copy(motorCurrentMin = it.roundToInt().toFloat())
        }
        SliderRow("Battery max", "${mc.batteryCurrentMax.roundToInt()} A", mc.batteryCurrentMax, 10f..35f) {
            draft = mc.copy(batteryCurrentMax = it.roundToInt().toFloat())
        }
        SliderRow("Battery regen max", "${mc.batteryCurrentMin.roundToInt()} A", mc.batteryCurrentMin, -25f..-2f) {
            draft = mc.copy(batteryCurrentMin = it.roundToInt().toFloat())
        }
        SliderRow("Max duty", "${(mc.maxDuty * 100f).roundToInt()}%", mc.maxDuty * 100f, 85f..99f) {
            draft = mc.copy(maxDuty = it.roundToInt() / 100f)
        }
        SliderRow("Duty current limit start", "${(mc.dutyStart * 100f).roundToInt()}%", mc.dutyStart * 100f, 85f..99f) {
            draft = mc.copy(dutyStart = it.roundToInt() / 100f)
        }
    }

    ConfigCard("Field Weakening (FOC)") {
        SliderRow("FW current max", "${mc.fwCurrentMax.roundToInt()} A", mc.fwCurrentMax, 0f..18f) {
            draft = mc.copy(fwCurrentMax = it.roundToInt().toFloat())
        }
        SliderRow("FW duty start", "${(mc.fwDutyStart * 100f).roundToInt()}%", mc.fwDutyStart * 100f, 75f..98f) {
            draft = mc.copy(fwDutyStart = it.roundToInt() / 100f)
        }
        SliderRow("FW ramp time", String.format("%.2f s", mc.fwRampTime), mc.fwRampTime, 0.05f..1.0f) {
            draft = mc.copy(fwRampTime = (it * 20f).roundToInt() / 20f)
        }
    }

    ConfigCard("Voltage, Thermals & Geometry") {
        SliderRow("Battery cut start", String.format("%.1f V", mc.batteryCutStart), mc.batteryCutStart, 29f..35f) {
            draft = mc.copy(batteryCutStart = (it * 2f).roundToInt() / 2f)
        }
        SliderRow("Battery cut end", String.format("%.1f V", mc.batteryCutEnd), mc.batteryCutEnd, 27f..32f) {
            draft = mc.copy(batteryCutEnd = (it * 2f).roundToInt() / 2f)
        }
        SliderRow("FET temp start", "${mc.tempFetStart.roundToInt()} °C", mc.tempFetStart, 50f..80f) {
            draft = mc.copy(tempFetStart = it.roundToInt().toFloat())
        }
        SliderRow("FET temp end", "${mc.tempFetEnd.roundToInt()} °C", mc.tempFetEnd, 60f..90f) {
            draft = mc.copy(tempFetEnd = it.roundToInt().toFloat())
        }
        Text(
            text = "Hall Table: ${mc.hallTable.joinToString(", ")}\nPoles: ${mc.motorPoles} · Wheel: ${String.format("%.3f", mc.wheelDiameterM)} m · ${mc.batteryCells}S ${mc.batteryAh} Ah",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = cs.onSurfaceVariant
        )
    }
}

@Composable
private fun AppCfgSection(vm: MainViewModel) {
    val appConf by vm.ble.appConf.collectAsStateWithLifecycle()
    var draft by remember(appConf) { mutableStateOf(appConf) }
    val cs = MaterialTheme.colorScheme

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledTonalButton(onClick = { vm.ble.requestAppConf() }, modifier = Modifier.weight(1f), shape = CircleShape) {
            Text("Read APPCONF")
        }
        Button(
            onClick = {
                draft?.let {
                    vm.ble.writeAppConf(it)
                    vm.showToast("APPCONF written to Flash")
                }
            },
            enabled = draft != null,
            modifier = Modifier.weight(1f),
            shape = CircleShape
        ) { Text("Write APPCONF") }
    }

    val ac = draft
    if (ac == null) {
        ConfigCard("App Configuration (476 B)") {
            Text("Connect scooter and tap Read APPCONF to edit ADC throttle, brake, timeout, and ramps.", color = cs.onSurfaceVariant)
        }
        return
    }

    ConfigCard("General") {
        Text(
            text = "VESC ID: ${ac.controllerId} · APP: ${ac.appToUse} · Timeout: ${ac.timeoutMsec} ms",
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace
        )
        SliderRow("Timeout", "${ac.timeoutMsec} ms", ac.timeoutMsec.toFloat(), 200f..3000f) {
            draft = ac.copy(timeoutMsec = (it / 100f).roundToInt() * 100)
        }
        SliderRow("Timeout brake", String.format("%.1f A", ac.timeoutBrakeCurrent), ac.timeoutBrakeCurrent, 0f..15f) {
            draft = ac.copy(timeoutBrakeCurrent = (it * 2f).roundToInt() / 2f)
        }
    }

    ConfigCard("ADC Throttle & Brake Curve") {
        SliderRow("Throttle start", String.format("%.2f V", ac.adcVoltageStart), ac.adcVoltageStart, 0.2f..1.5f) {
            draft = ac.copy(adcVoltageStart = (it * 50f).roundToInt() / 50f)
        }
        SliderRow("Throttle end", String.format("%.2f V", ac.adcVoltageEnd), ac.adcVoltageEnd, 2.0f..3.3f) {
            draft = ac.copy(adcVoltageEnd = (it * 50f).roundToInt() / 50f)
        }
        SliderRow("Brake start", String.format("%.2f V", ac.adcVoltage2Start), ac.adcVoltage2Start, 0.2f..1.5f) {
            draft = ac.copy(adcVoltage2Start = (it * 50f).roundToInt() / 50f)
        }
        SliderRow("Brake end", String.format("%.2f V", ac.adcVoltage2End), ac.adcVoltage2End, 2.0f..3.3f) {
            draft = ac.copy(adcVoltage2End = (it * 50f).roundToInt() / 50f)
        }
        SliderRow("Throttle expo", String.format("%.2f", ac.adcThrottleExp), ac.adcThrottleExp, -1f..1f) {
            draft = ac.copy(adcThrottleExp = (it * 20f).roundToInt() / 20f)
        }
        SliderRow("Positive ramp", String.format("%.2f s", ac.adcRampTimePos), ac.adcRampTimePos, 0f..1.5f) {
            draft = ac.copy(adcRampTimePos = (it * 20f).roundToInt() / 20f)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("ADC input filter", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = ac.adcUseFilter, onCheckedChange = { draft = ac.copy(adcUseFilter = it) })
        }
    }
}

@Composable
private fun ProfilesSection(vm: MainViewModel) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val mc by vm.ble.mcConf.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    prefs.profiles.forEach { p ->
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(p.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${p.motorMaxA.roundToInt()}A ph · ${p.battMaxA.roundToInt()}A bat · FW ${p.fwMaxA.roundToInt()}A@${p.fwDutyPct}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilledTonalButton(onClick = { vm.applyProfile(p) }, shape = CircleShape) { Text("Apply") }
                    IconButton(onClick = { vm.deleteProfile(p.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }

    Button(
        onClick = {
            val c = mc
            val prof = RideProfile(
                id = "p_${System.currentTimeMillis()}",
                name = "Saved ${prefs.profiles.size + 1}",
                motorMaxA = c?.motorCurrentMax ?: 48f,
                battMaxA = c?.batteryCurrentMax ?: 28f,
                fwMaxA = c?.fwCurrentMax ?: 9f,
                fwDutyPct = ((c?.fwDutyStart ?: 0.89f) * 100f).roundToInt(),
                speedLimitKmh = 1337
            )
            vm.addProfile(prof)
        },
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text("Save Current Config as Profile")
    }
}

@Composable
private fun SystemFwThemeSection(vm: MainViewModel) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val fw by vm.ble.fwInfo.collectAsStateWithLifecycle()
    val termLines by vm.ble.terminalLines.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var cmdInput by remember { mutableStateOf("") }
    var xpkgStatus by remember { mutableStateOf("Select .xpkg (XESC / XDAS) to verify package") }
    val cs = MaterialTheme.colorScheme

    val xpkgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                val magic = if (bytes.size >= 4) String(bytes, 0, 4, Charsets.US_ASCII) else ""
                xpkgStatus = if (magic == "XESC" || magic == "XDAS") {
                    "Valid $magic package (${bytes.size} bytes) — ready for OTA"
                } else {
                    "Invalid package header ($magic, ${bytes.size} bytes)"
                }
            }
        }
    }

    // Material 3 Expressive & Monet Dynamic Color (Persisted in DataStore!)
    ConfigCard("Material 3 Expressive & Monet") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThemeMode.entries.forEach { m ->
                val sel = prefs.themeMode == m
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (sel) cs.primaryContainer else cs.surfaceContainerHighest)
                        .clickable { vm.setThemeMode(m) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(m.label, style = MaterialTheme.typography.labelMedium, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Dynamic Color (Monet)", style = MaterialTheme.typography.bodyLarge)
                Text("Wallpaper palette on Android 12+", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            }
            Switch(checked = prefs.dynamicColor, onCheckedChange = { vm.setDynamicColor(it) })
        }

        if (!prefs.dynamicColor) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AccentPreset.entries.forEach { p ->
                    val sel = prefs.accentPreset == p
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (sel) cs.primaryContainer else cs.surfaceContainerHighest)
                            .clickable { vm.setAccentPreset(p) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(p.label, style = MaterialTheme.typography.labelSmall, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                    }
                }
            }
        }
    }

    // Firmware & OTA info
    ConfigCard("Firmware & OTA (.xpkg)") {
        Text(
            text = "FW: ${fw.fwMajor}.${fw.fwMinor} · HW: ${fw.hwName.ifBlank { "--" }}\nUUID: ${fw.uuidHex.ifBlank { "--" }}",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = cs.onSurfaceVariant
        )
        Text(xpkgStatus, style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton(
            onClick = { xpkgPicker.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape
        ) { Text("Verify .xpkg Firmware Package") }
    }

    // VESC Terminal
    ConfigCard("VESC Terminal") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 100.dp, max = 180.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(cs.surfaceContainerLowest)
                .padding(12.dp)
        ) {
            Text(
                text = if (termLines.isEmpty()) "Ready. Try: mode, status, faults" else termLines.takeLast(14).joinToString("\n"),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurface
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = cmdInput,
                onValueChange = { cmdInput = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("mode / status") },
                shape = RoundedCornerShape(16.dp)
            )
            Button(
                onClick = {
                    if (cmdInput.isNotBlank()) {
                        vm.ble.sendTerminalCmd(cmdInput.trim())
                        cmdInput = ""
                    }
                },
                shape = CircleShape
            ) { Text("Send") }
        }
    }
}

@Composable
private fun ConfigCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
            content()
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = cs.onSurface)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}
