package com.openmi.ride.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.ui.theme.AccentPreset
import kotlin.math.roundToInt

@Composable
fun ConfigScreen(vm: MainViewModel) {
    val openMi by vm.ble.openMi.collectAsStateWithLifecycle()
    val mcConf by vm.ble.mcConf.collectAsStateWithLifecycle()
    val termLines by vm.ble.terminalLines.collectAsStateWithLifecycle()
    val darkTheme by vm.darkTheme.collectAsStateWithLifecycle()
    val preset by vm.accentPreset.collectAsStateWithLifecycle()

    var draftOpenMi by remember(openMi) { mutableStateOf(openMi) }
    var draftMc by remember(mcConf) { mutableStateOf(mcConf) }
    var cmdInput by remember { mutableStateOf("") }

    val cs = MaterialTheme.colorScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("OpenMi & VESC Config", style = MaterialTheme.typography.headlineSmall)

        // 1. OpenMi Ride Modes & Cruise
        Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Ride modes (Battery Amps)", style = MaterialTheme.typography.titleMedium)

                SliderRow("Eco speed", "${draftOpenMi.ecoKmh} km/h", draftOpenMi.ecoKmh.toFloat(), 5f..35f) {
                    draftOpenMi = draftOpenMi.copy(ecoKmh = it.roundToInt())
                }
                SliderRow("Eco current", "${draftOpenMi.ecoAmp} A", draftOpenMi.ecoAmp.toFloat(), 5f..30f) {
                    draftOpenMi = draftOpenMi.copy(ecoAmp = it.roundToInt())
                }
                SliderRow("Drive speed", "${draftOpenMi.driveKmh} km/h", draftOpenMi.driveKmh.toFloat(), 10f..40f) {
                    draftOpenMi = draftOpenMi.copy(driveKmh = it.roundToInt())
                }
                SliderRow("Drive current", "${draftOpenMi.driveAmp} A", draftOpenMi.driveAmp.toFloat(), 8f..32f) {
                    draftOpenMi = draftOpenMi.copy(driveAmp = it.roundToInt())
                }
                SliderRow("Sport current", "${draftOpenMi.sportAmp} A", draftOpenMi.sportAmp.toFloat(), 10f..35f) {
                    draftOpenMi = draftOpenMi.copy(sportAmp = it.roundToInt())
                }
                SliderRow("Kickstart", "${draftOpenMi.kickstartKmh} km/h", draftOpenMi.kickstartKmh.toFloat(), 0f..8f) {
                    draftOpenMi = draftOpenMi.copy(kickstartKmh = it.roundToInt())
                }

                // Cruise selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Cruise Off", 1 to "Time", 2 to "Double-Tap").forEach { (id, lbl) ->
                        val sel = draftOpenMi.cruiseMode == id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) cs.primaryContainer else cs.surfaceContainerHigh)
                                .clickable { draftOpenMi = draftOpenMi.copy(cruiseMode = id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = { vm.ble.sendTerminalCmd("mode") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Read") }
                    Button(
                        onClick = { vm.ble.saveOpenMiSettings(draftOpenMi) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Save Flash") }
                }
            }
        }

        // 2. VESC Motor Config (McConf 484B patch-preserving)
        Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("VESC Motor (McConf)", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { vm.ble.requestMcConf() }) { Text("Read") }
                }

                val mc = draftMc
                if (mc == null) {
                    Text("Connect scooter and tap Read to load live 484-byte MCCONF.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                } else {
                    SliderRow("Motor phase max", "${mc.motorCurrentMax.roundToInt()} A", mc.motorCurrentMax, 20f..65f) {
                        draftMc = mc.copy(motorCurrentMax = it.roundToInt().toFloat())
                    }
                    SliderRow("Battery max", "${mc.batteryCurrentMax.roundToInt()} A", mc.batteryCurrentMax, 12f..35f) {
                        draftMc = mc.copy(batteryCurrentMax = it.roundToInt().toFloat())
                    }
                    SliderRow("Field Weakening", "${mc.fwCurrentMax.roundToInt()} A", mc.fwCurrentMax, 0f..18f) {
                        draftMc = mc.copy(fwCurrentMax = it.roundToInt().toFloat())
                    }
                    SliderRow("FW Duty Start", "${(mc.fwDutyStart * 100f).roundToInt()}%", mc.fwDutyStart * 100f, 75f..98f) {
                        draftMc = mc.copy(fwDutyStart = it.roundToInt() / 100f)
                    }
                    SliderRow("Battery Cut Start", String.format("%.1f V", mc.batteryCutStart), mc.batteryCutStart, 29f..35f) {
                        draftMc = mc.copy(batteryCutStart = (it * 2f).roundToInt() / 2f)
                    }
                    Button(
                        onClick = { vm.ble.writeMcConf(mc) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Write MCCONF to Controller") }
                }
            }
        }

        // 3. Material 3 Expressive Appearance
        Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Material 3 Expressive", style = MaterialTheme.typography.titleMedium)
                    Switch(checked = darkTheme, onCheckedChange = { vm.setDarkTheme(it) })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AccentPreset.entries.forEach { p ->
                        val sel = preset == p
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sel) cs.primaryContainer else cs.surfaceContainerHigh)
                                .clickable { vm.setAccentPreset(p) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(p.label, style = MaterialTheme.typography.labelMedium, color = if (sel) cs.onPrimaryContainer else cs.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }

        // 4. VESC Terminal
        Surface(shape = RoundedCornerShape(24.dp), color = cs.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("VESC Terminal", style = MaterialTheme.typography.titleMedium)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 90.dp, max = 180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0A0D12))
                        .padding(10.dp)
                ) {
                    Text(
                        text = if (termLines.isEmpty()) "Ready. Try: mode, status" else termLines.takeLast(12).joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFD0D7E2)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("mode / status") },
                        shape = RoundedCornerShape(14.dp)
                    )
                    Button(
                        onClick = {
                            if (cmdInput.isNotBlank()) {
                                vm.ble.sendTerminalCmd(cmdInput.trim())
                                cmdInput = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Send") }
                }
            }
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            Text(valueText, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace, color = cs.onSurface)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}
