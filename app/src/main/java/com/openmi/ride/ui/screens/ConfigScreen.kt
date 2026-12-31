package com.openmi.ride.ui.screens

import android.net.Uri
import androidx.compose.ui.res.stringResource
import com.openmi.ride.R
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.vesc.OpenMiSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import java.io.DataInputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.data.RideProfile
import com.openmi.ride.vesc.AppConfPatch
import com.openmi.ride.vesc.McConfPatch
import kotlin.math.roundToInt

internal enum class ConfigSection(@androidx.annotation.StringRes val label: Int) {
    MOTOR(R.string.motor_cfg),
    APP(R.string.app_cfg),
    OPENMI(R.string.openmi),
    PROFILES(R.string.profiles),
    SYSTEM(R.string.firmware)
}

private fun defaultMcConfPreview() = McConfPatch(
    rawPayload = ByteArray(484),
    motorType = 2,
    sensorMode = 2,
    motorCurrentMax = 48f,
    motorCurrentMin = -35f,
    batteryCurrentMax = 28f,
    batteryCurrentMin = -12f,
    absCurrentMax = 110f,
    minVin = 8f,
    maxVin = 57f,
    batteryCutStart = 31.5f,
    batteryCutEnd = 29.0f,
    tempFetStart = 65f,
    tempFetEnd = 80f,
    tempMotorStart = 85f,
    tempMotorEnd = 100f,
    maxDuty = 0.95f,
    wattMax = 15000f,
    wattMin = -15000f,
    dutyStart = 0.95f,
    focSensorMode = 2,
    focMotorR = 0.145f,
    focMotorL = 0.00018f,
    focFluxLinkage = 0.0125f,
    fwCurrentMax = 9f,
    fwDutyStart = 0.89f,
    fwRampTime = 0.25f,
    hallTable = listOf(255, 1, 3, 2, 5, 6, 4, 255),
    motorPoles = 30,
    wheelDiameterM = 0.241f,
    batteryCells = 10,
    batteryAh = 12.8f
)

private fun defaultAppConfPreview() = AppConfPatch(
    rawPayload = ByteArray(476),
    controllerId = 0,
    timeoutMsec = 1000,
    timeoutBrakeCurrent = 0f,
    appToUse = 5, // ADC + UART
    adcCtrlType = 8, // Current No Rev Brake ADC2
    adcHyst = 0.15f,
    adcVoltageStart = 0.88f,
    adcVoltageEnd = 2.68f,
    adcVoltageCenter = 1.78f,
    adcVoltage2Start = 0.88f,
    adcVoltage2End = 2.68f,
    adcUseFilter = true,
    adcSafeStart = true,
    adcThrottleExp = 0.20f,
    adcThrottleExpBrake = 0.10f,
    adcRampTimePos = 0.25f,
    adcRampTimeNeg = 0.15f
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun ConfigScreen(
    vm: MainViewModel, clearance: Dp, section: ConfigSection, onSelect: (ConfigSection) -> Unit
) {
    val motion = MaterialTheme.motionScheme
    val connection by vm.ble.connectionState.collectAsStateWithLifecycle()
    val connected = connection == BleConnectionState.CONNECTED
    val status by vm.ble.statusBanner.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 850.dp).fillMaxSize()
            .padding(bottom = clearance).consumeWindowInsets(PaddingValues(bottom = clearance)).imePadding()) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fit = maxWidth >= 382.dp * LocalDensity.current.fontScale
                val tabs: @Composable () -> Unit = {
                    ConfigSection.entries.forEach { entry ->
                        Tab(selected = entry == section, onClick = { onSelect(entry) },
                            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 3.dp)) {
                            Text(stringResource(entry.label), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (fit) {
                    PrimaryTabRow(selectedTabIndex = section.ordinal, divider = {}, tabs = tabs)
                } else {
                    PrimaryScrollableTabRow(selectedTabIndex = section.ordinal, edgePadding = 4.dp,
                        divider = {}, tabs = tabs)
                }
            }
            AnimatedContent(
                targetState = section,
                transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
                label = "cfgSection"
            ) { active ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(if (active <= ConfigSection.OPENMI) 5.dp else 12.dp)
                ) {
                    when (active) {
                        ConfigSection.MOTOR -> {
                            val mc by vm.ble.mcConf.collectAsStateWithLifecycle()
                            val defaults by vm.ble.mcDefaults.collectAsStateWithLifecycle()
                            LaunchedEffect(connected, mc) {
                                if (connected && mc == null) vm.ble.requestMcConf()
                            }
                            ParameterEditor(active, motorPages, 1, mc, remember { defaultMcConfPreview() },
                                defaults, connected, status, vm.ble::requestMcConf,
                                { vm.ble.requestDefaults(motor = true) }, vm.ble::writeMcConf) {
                                it.batteryCutStart > it.batteryCutEnd && it.tempFetStart < it.tempFetEnd &&
                                    it.tempMotorStart < it.tempMotorEnd
                            }
                        }
                        ConfigSection.APP -> {
                            val app by vm.ble.appConf.collectAsStateWithLifecycle()
                            val defaults by vm.ble.appDefaults.collectAsStateWithLifecycle()
                            LaunchedEffect(connected, app) {
                                if (connected && app == null) vm.ble.requestAppConf()
                            }
                            ParameterEditor(active, appPages, 1, app, remember { defaultAppConfPreview() },
                                defaults, connected, status, vm.ble::requestAppConf,
                                { vm.ble.requestDefaults(motor = false) }, vm.ble::writeAppConf) {
                                it.adcVoltageStart < it.adcVoltageEnd && it.adcVoltage2Start < it.adcVoltage2End
                            }
                        }
                        ConfigSection.OPENMI -> {
                            val modes by vm.ble.openMi.collectAsStateWithLifecycle()
                            val ready by vm.ble.modesRead.collectAsStateWithLifecycle()
                            val defaults = remember { OpenMiSettings() }
                            LaunchedEffect(connected, ready) {
                                if (connected && !ready) vm.ble.requestOpenMiModes()
                            }
                            ParameterEditor(active, openmiPages, 0, modes.takeIf { ready }, defaults,
                                defaults, connected, status, vm.ble::requestOpenMiModes, {},
                                vm.ble::saveOpenMiSettings)
                        }
                        ConfigSection.PROFILES -> ProfilesSection(vm)
                        ConfigSection.SYSTEM -> FirmwareSection(vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilesSection(vm: MainViewModel) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val mc by vm.ble.mcConf.collectAsStateWithLifecycle()
    val modes by vm.ble.openMi.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

    val ready by vm.ble.modesRead.collectAsStateWithLifecycle()
    val status by vm.ble.statusBanner.collectAsStateWithLifecycle()
    val pending = status.startsWith("Waiting for ")
    when {
        pending -> Text(stringResource(R.string.config_pending))
        status.startsWith("Write unconfirmed") -> Text(stringResource(R.string.config_unconfirmed), color = cs.error)
        status.endsWith("ACK OK") -> Text(stringResource(R.string.config_written))
    }
    var selected by remember(mc) { mutableStateOf<RideProfile?>(null) }
    selected?.let { profile ->
        ConfirmWrite(profile.name, onDismiss = { selected = null }) {
            selected = null
            vm.applyProfile(profile)
        }
    }
    prefs.profiles.forEach { p ->
        Surface(
            shape = RoundedCornerShape(22.dp),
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
                    FilledTonalButton(enabled = mc != null && ready && !pending, onClick = { selected = p }, shape = CircleShape) { Text("Apply") }
                    IconButton(onClick = { vm.deleteProfile(p.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = cs.onSurfaceVariant)
                    }
                }
            }
        }
    }

    Button(
        enabled = mc != null && ready,
        onClick = {
            val c = mc ?: return@Button
            val prof = RideProfile(
                id = "p_${System.currentTimeMillis()}",
                name = "Saved ${prefs.profiles.size + 1}",
                motorMaxA = c.motorCurrentMax,
                battMaxA = c.batteryCurrentMax,
                fwMaxA = c.fwCurrentMax,
                fwDutyPct = (c.fwDutyStart * 100f).roundToInt(),
                speedLimitKmh = modes.sportKmh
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
private fun FirmwareSection(vm: MainViewModel) {
    val fw by vm.ble.fwInfo.collectAsStateWithLifecycle()
    val termLines by vm.ble.terminalLines.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var cmdInput by remember { mutableStateOf("") }
    var xpkgStatus by remember { mutableStateOf("Select .xpkg to inspect the header (XESC / XDAS)") }
    val cs = MaterialTheme.colorScheme

    val scope = rememberCoroutineScope()
    val xpkgPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            xpkgStatus = withContext(Dispatchers.IO) {
                try {
                    val bytes = ByteArray(4)
                    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    DataInputStream(stream).use { it.readFully(bytes) }
                    when (val magic = String(bytes, Charsets.US_ASCII)) {
                        "XESC", "XDAS" -> "$magic header detected. Contents and compatibility unverified."
                        else -> "Unknown package header"
                    }
                } catch (_: IOException) {
                    "Cannot read package header"
                } catch (_: SecurityException) {
                    "Cannot access package"
                }
            }
        }
    }

    ConfigCard("Firmware & OTA (.xpkg)") {
        Text(
            text = if (fw.hwName.isBlank()) stringResource(R.string.not_available) else "FW: ${fw.fwMajor}.${fw.fwMinor} · HW: ${fw.hwName.ifBlank { "--" }}\nUUID: ${fw.uuidHex.ifBlank { "--" }}",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = cs.onSurfaceVariant
        )
        Text(xpkgStatus, style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton(
            onClick = { xpkgPicker.launch(arrayOf("*/*")) },
            modifier = Modifier.fillMaxWidth(),
            shape = CircleShape
        ) { Text("Check .xpkg header") }
    }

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
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            content()
        }
    }
}
