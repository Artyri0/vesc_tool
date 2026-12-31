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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.data.RideProfile
import com.openmi.ride.data.ThemeMode
import com.openmi.ride.ui.theme.AccentPreset
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.ui.theme.tactilePressScale
import com.openmi.ride.vesc.AppConfPatch
import com.openmi.ride.vesc.McConfPatch
import kotlin.math.roundToInt

private enum class ConfigSection(val label: String) {
    MOTOR("Motor Cfg"),
    APP("App Cfg"),
    OPENMI("OpenMi"),
    PROFILES("Profiles"),
    SYSTEM("FW & Style")
}

private enum class MotorCategory(val label: String) {
    GENERAL("General"),
    CURRENT_DUTY("Current & Duty"),
    VOLTAGE_TEMP("Voltage & Temp"),
    FOC_FW("FOC & Field Weakening"),
    HALL("Hall Sensors"),
    SETUP_INFO("Additional Info")
}

private enum class AppCategory(val label: String) {
    GENERAL("General"),
    ADC_MAPPING("ADC Mapping"),
    ADC_CURVE("ADC Curve & Ramps")
}

private val MOTOR_TYPES = listOf("BLDC", "DC", "FOC")
private val SENSOR_MODES = listOf("Sensorless", "Sensored", "Hybrid")
private val FOC_SENSOR_MODES = listOf("Sensorless", "Encoder", "Hall Sensors", "HFI")
private val APP_TO_USE_OPTIONS = listOf(
    "No App", "PPM", "ADC", "UART", "PPM and UART", "ADC and UART",
    "Nunchuk", "NRF", "Custom", "Balance", "PAS", "ADC and PAS"
)
private val ADC_CTRL_TYPES = listOf(
    "Off",
    "Current",
    "Current No Reverse",
    "Current No Reverse Brake Center",
    "Current No Reverse Brake Button",
    "Current No Reverse Brake ADC2",
    "Current No Reverse Brake ADC2 Button",
    "Duty",
    "Duty No Reverse",
    "PID",
    "PID No Reverse"
)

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
    adcCtrlType = 5, // Current No Rev Brake ADC2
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConfigScreen(vm: MainViewModel, clearance: Dp) {
    var section by remember { mutableStateOf(ConfigSection.MOTOR) }
    var helpDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp)
    ) {
        // Expressive shape-morphing horizontal section tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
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
                        .heightIn(min = 48.dp)
                        .clip(shape)
                        .background(bg)
                        .clickable { section = sec }
                        .padding(horizontal = 14.dp),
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

        Spacer(Modifier.height(10.dp))

        AnimatedContent(
            targetState = section,
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            label = "cfgSection"
        ) { active ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = clearance)
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (active) {
                    ConfigSection.MOTOR -> MotorCfgSection(vm) { t, m -> helpDialog = t to m }
                    ConfigSection.APP -> AppCfgSection(vm) { t, m -> helpDialog = t to m }
                    ConfigSection.OPENMI -> OpenMiSection(vm) { t, m -> helpDialog = t to m }
                    ConfigSection.PROFILES -> ProfilesSection(vm)
                    ConfigSection.SYSTEM -> SystemFwThemeSection(vm)
                }
            }
        }
    }

    helpDialog?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { helpDialog = null },
            title = { Text(title, style = MaterialTheme.typography.titleMedium) },
            text = { Text(message, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { helpDialog = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun MotorCfgSection(
    vm: MainViewModel,
    onHelp: (String, String) -> Unit
) {
    val liveMc by vm.ble.mcConf.collectAsStateWithLifecycle()
    val defaults = remember { defaultMcConfPreview() }
    val baseline = liveMc ?: defaults
    var draft by remember(liveMc) { mutableStateOf(baseline) }
    var category by remember { mutableStateOf(MotorCategory.CURRENT_DUTY) }
    val cs = MaterialTheme.colorScheme

    // Read / Write Header Bar
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { vm.ble.requestMcConf() },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read MC")
        }
        Button(
            onClick = {
                if (liveMc != null) {
                    vm.ble.writeMcConf(draft)
                    vm.showToast("MCCONF written to Flash")
                }
            },
            enabled = liveMc != null,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Write MC")
        }
    }

    if (liveMc == null) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Text(
                    "Preview mode (M365 Pro defaults). Connect scooter & tap Read MC to edit live 484-byte MCCONF.",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSecondaryContainer
                )
            }
        }
    }

    // Category Dropdown (VESC Tool style)
    CategoryDropdown(
        label = "Motor Cfg Page",
        selected = category.label,
        options = MotorCategory.entries.map { it.label },
        onSelect = { idx -> category = MotorCategory.entries[idx] }
    )

    when (category) {
        MotorCategory.GENERAL -> {
            VescEnumParamCard(
                title = "Motor Type",
                options = MOTOR_TYPES,
                selectedIndex = draft.motorType.coerceIn(0, MOTOR_TYPES.lastIndex),
                onSelect = { draft = draft.copy(motorType = it) },
                onCurrent = { draft = draft.copy(motorType = baseline.motorType) },
                onDefault = { draft = draft.copy(motorType = defaults.motorType) },
                onHelp = { onHelp("Motor Type", "Commutation method. Always use FOC for silent sinusoidal drive on Xiaomi M365 hub motors.") }
            )
            VescEnumParamCard(
                title = "Sensor Mode",
                options = SENSOR_MODES,
                selectedIndex = draft.sensorMode.coerceIn(0, SENSOR_MODES.lastIndex),
                onSelect = { draft = draft.copy(sensorMode = it) },
                onCurrent = { draft = draft.copy(sensorMode = baseline.sensorMode) },
                onDefault = { draft = draft.copy(sensorMode = defaults.sensorMode) },
                onHelp = { onHelp("Sensor Mode", "Hybrid uses Hall sensors at low speed for smooth starts and switches to sensorless observer at higher ERPM.") }
            )
            VescEnumParamCard(
                title = "FOC Sensor Mode",
                options = FOC_SENSOR_MODES,
                selectedIndex = draft.focSensorMode.coerceIn(0, FOC_SENSOR_MODES.lastIndex),
                onSelect = { draft = draft.copy(focSensorMode = it) },
                onCurrent = { draft = draft.copy(focSensorMode = baseline.focSensorMode) },
                onDefault = { draft = draft.copy(focSensorMode = defaults.focSensorMode) },
                onHelp = { onHelp("FOC Sensor Mode", "Select Hall Sensors for Xiaomi M365 motors with 3x digital Hall sensors.") }
            )
        }

        MotorCategory.CURRENT_DUTY -> {
            VescNumericParamCard(
                title = "Motor Current Max",
                unit = "A",
                value = draft.motorCurrentMax,
                step = 1f,
                decimals = 1,
                range = 5f..80f,
                onValue = { draft = draft.copy(motorCurrentMax = it) },
                onCurrent = { draft = draft.copy(motorCurrentMax = baseline.motorCurrentMax) },
                onDefault = { draft = draft.copy(motorCurrentMax = defaults.motorCurrentMax) },
                onHelp = { onHelp("Motor Current Max", "Maximum phase current during acceleration. Controls low-end torque. Safe M365 Pro range: 40–55 A.") }
            )
            VescNumericParamCard(
                title = "Motor Current Max Brake",
                unit = "A",
                value = draft.motorCurrentMin,
                step = 1f,
                decimals = 1,
                range = -65f..-5f,
                onValue = { draft = draft.copy(motorCurrentMin = it) },
                onCurrent = { draft = draft.copy(motorCurrentMin = baseline.motorCurrentMin) },
                onDefault = { draft = draft.copy(motorCurrentMin = defaults.motorCurrentMin) },
                onHelp = { onHelp("Motor Current Max Brake", "Negative phase current limit for regenerative braking. Typical M365 Pro: -30 to -40 A.") }
            )
            VescNumericParamCard(
                title = "Battery Current Max",
                unit = "A",
                value = draft.batteryCurrentMax,
                step = 1f,
                decimals = 1,
                range = 5f..40f,
                onValue = { draft = draft.copy(batteryCurrentMax = it) },
                onCurrent = { draft = draft.copy(batteryCurrentMax = baseline.batteryCurrentMax) },
                onDefault = { draft = draft.copy(batteryCurrentMax = defaults.batteryCurrentMax) },
                onHelp = { onHelp("Battery Current Max", "Maximum DC current drawn from the 10S pack. Protects BMS and aged cells. M365 Pro 10S4P: 25–28 A.") }
            )
            VescNumericParamCard(
                title = "Battery Current Max Regen",
                unit = "A",
                value = draft.batteryCurrentMin,
                step = 1f,
                decimals = 1,
                range = -25f..-1f,
                onValue = { draft = draft.copy(batteryCurrentMin = it) },
                onCurrent = { draft = draft.copy(batteryCurrentMin = baseline.batteryCurrentMin) },
                onDefault = { draft = draft.copy(batteryCurrentMin = defaults.batteryCurrentMin) },
                onHelp = { onHelp("Battery Current Max Regen", "Maximum charging current pushed back into the battery during regen braking. Keep within -10 to -15 A for 10S4P.") }
            )
            VescNumericParamCard(
                title = "Absolute Maximum Current",
                unit = "A",
                value = draft.absCurrentMax,
                step = 5f,
                decimals = 1,
                range = 40f..160f,
                onValue = { draft = draft.copy(absCurrentMax = it) },
                onCurrent = { draft = draft.copy(absCurrentMax = baseline.absCurrentMax) },
                onDefault = { draft = draft.copy(absCurrentMax = defaults.absCurrentMax) },
                onHelp = { onHelp("Absolute Maximum Current", "Hardware fault trip threshold (ABS_OVER_CURRENT). Must stay well above Motor Current Max.") }
            )
            VescNumericParamCard(
                title = "Maximum Duty Cycle",
                unit = "%",
                value = draft.maxDuty * 100f,
                step = 1f,
                decimals = 1,
                range = 50f..98f,
                onValue = { draft = draft.copy(maxDuty = it / 100f) },
                onCurrent = { draft = draft.copy(maxDuty = baseline.maxDuty) },
                onDefault = { draft = draft.copy(maxDuty = defaults.maxDuty) },
                onHelp = { onHelp("Maximum Duty Cycle", "Maximum PWM duty cycle applied to the motor. 95% is standard for FOC.") }
            )
            VescNumericParamCard(
                title = "Duty Cycle Current Limit Start",
                unit = "%",
                value = draft.dutyStart * 100f,
                step = 1f,
                decimals = 1,
                range = 70f..98f,
                onValue = { draft = draft.copy(dutyStart = it / 100f) },
                onCurrent = { draft = draft.copy(dutyStart = baseline.dutyStart) },
                onDefault = { draft = draft.copy(dutyStart = defaults.dutyStart) },
                onHelp = { onHelp("Duty Cycle Current Limit Start", "Duty percentage where current begins tapering smoothly toward Maximum Duty Cycle.") }
            )
        }

        MotorCategory.VOLTAGE_TEMP -> {
            VescNumericParamCard(
                title = "Battery Voltage Cutoff Start",
                unit = "V",
                value = draft.batteryCutStart,
                step = 0.5f,
                decimals = 2,
                range = 28f..36f,
                onValue = { draft = draft.copy(batteryCutStart = it) },
                onCurrent = { draft = draft.copy(batteryCutStart = baseline.batteryCutStart) },
                onDefault = { draft = draft.copy(batteryCutStart = defaults.batteryCutStart) },
                onHelp = { onHelp("Battery Cutoff Start", "Pack voltage where soft power reduction begins to prevent over-discharge (10S: 31.0–32.0 V).") }
            )
            VescNumericParamCard(
                title = "Battery Voltage Cutoff End",
                unit = "V",
                value = draft.batteryCutEnd,
                step = 0.5f,
                decimals = 2,
                range = 26f..33f,
                onValue = { draft = draft.copy(batteryCutEnd = it) },
                onCurrent = { draft = draft.copy(batteryCutEnd = baseline.batteryCutEnd) },
                onDefault = { draft = draft.copy(batteryCutEnd = defaults.batteryCutEnd) },
                onHelp = { onHelp("Battery Cutoff End", "Pack voltage where motor drive power reaches 0% (10S: 29.0–30.0 V).") }
            )
            VescNumericParamCard(
                title = "MOSFET Temp Cutoff Start",
                unit = "°C",
                value = draft.tempFetStart,
                step = 1f,
                decimals = 1,
                range = 45f..85f,
                onValue = { draft = draft.copy(tempFetStart = it) },
                onCurrent = { draft = draft.copy(tempFetStart = baseline.tempFetStart) },
                onDefault = { draft = draft.copy(tempFetStart = defaults.tempFetStart) },
                onHelp = { onHelp("MOSFET Temp Start", "Controller temperature at which current throttling begins.") }
            )
            VescNumericParamCard(
                title = "MOSFET Temp Cutoff End",
                unit = "°C",
                value = draft.tempFetEnd,
                step = 1f,
                decimals = 1,
                range = 55f..95f,
                onValue = { draft = draft.copy(tempFetEnd = it) },
                onCurrent = { draft = draft.copy(tempFetEnd = baseline.tempFetEnd) },
                onDefault = { draft = draft.copy(tempFetEnd = defaults.tempFetEnd) },
                onHelp = { onHelp("MOSFET Temp End", "Controller temperature at which output is completely cut to protect MOSFETs.") }
            )
            VescNumericParamCard(
                title = "Motor Temp Cutoff Start",
                unit = "°C",
                value = draft.tempMotorStart,
                step = 1f,
                decimals = 1,
                range = 60f..110f,
                onValue = { draft = draft.copy(tempMotorStart = it) },
                onCurrent = { draft = draft.copy(tempMotorStart = baseline.tempMotorStart) },
                onDefault = { draft = draft.copy(tempMotorStart = defaults.tempMotorStart) },
                onHelp = { onHelp("Motor Temp Start", "Motor winding temperature threshold for thermal current limiting.") }
            )
            VescNumericParamCard(
                title = "Motor Temp Cutoff End",
                unit = "°C",
                value = draft.tempMotorEnd,
                step = 1f,
                decimals = 1,
                range = 70f..125f,
                onValue = { draft = draft.copy(tempMotorEnd = it) },
                onCurrent = { draft = draft.copy(tempMotorEnd = baseline.tempMotorEnd) },
                onDefault = { draft = draft.copy(tempMotorEnd = defaults.tempMotorEnd) },
                onHelp = { onHelp("Motor Temp End", "Motor winding temperature where drive power is cut off.") }
            )
        }

        MotorCategory.FOC_FW -> {
            VescNumericParamCard(
                title = "Field Weakening Current Max",
                unit = "A",
                value = draft.fwCurrentMax,
                step = 0.5f,
                decimals = 1,
                range = 0f..20f,
                onValue = { draft = draft.copy(fwCurrentMax = it) },
                onCurrent = { draft = draft.copy(fwCurrentMax = baseline.fwCurrentMax) },
                onDefault = { draft = draft.copy(fwCurrentMax = defaults.fwCurrentMax) },
                onHelp = { onHelp("Field Weakening Current Max", "Negative d-axis current injected at high speed to push past base RPM. Safe M365 Pro: 6–10 A.") }
            )
            VescNumericParamCard(
                title = "Field Weakening Duty Start",
                unit = "%",
                value = draft.fwDutyStart * 100f,
                step = 1f,
                decimals = 1,
                range = 60f..97f,
                onValue = { draft = draft.copy(fwDutyStart = it / 100f) },
                onCurrent = { draft = draft.copy(fwDutyStart = baseline.fwDutyStart) },
                onDefault = { draft = draft.copy(fwDutyStart = defaults.fwDutyStart) },
                onHelp = { onHelp("Field Weakening Duty Start", "Duty cycle where Field Weakening begins engaging. Higher = better battery efficiency.") }
            )
            VescNumericParamCard(
                title = "Field Weakening Ramp Time",
                unit = "s",
                value = draft.fwRampTime,
                step = 0.05f,
                decimals = 2,
                range = 0.05f..1.5f,
                onValue = { draft = draft.copy(fwRampTime = it) },
                onCurrent = { draft = draft.copy(fwRampTime = baseline.fwRampTime) },
                onDefault = { draft = draft.copy(fwRampTime = defaults.fwRampTime) },
                onHelp = { onHelp("Field Weakening Ramp Time", "Time constant for ramping FW current in/out to prevent sudden surges.") }
            )
            VescNumericParamCard(
                title = "Motor Resistance (R)",
                unit = "Ω",
                value = draft.focMotorR,
                step = 0.005f,
                decimals = 4,
                range = 0.01f..2f,
                onValue = { draft = draft.copy(focMotorR = it) },
                onCurrent = { draft = draft.copy(focMotorR = baseline.focMotorR) },
                onDefault = { draft = draft.copy(focMotorR = defaults.focMotorR) },
                onHelp = { onHelp("FOC Motor Resistance", "Measured phase-to-neutral winding resistance (Ohm). Normally set by FOC motor detection.") }
            )
            VescNumericParamCard(
                title = "Motor Inductance (L)",
                unit = "µH",
                value = draft.focMotorL * 1_000_000f,
                step = 5f,
                decimals = 1,
                range = 10f..2000f,
                onValue = { draft = draft.copy(focMotorL = it / 1_000_000f) },
                onCurrent = { draft = draft.copy(focMotorL = baseline.focMotorL) },
                onDefault = { draft = draft.copy(focMotorL = defaults.focMotorL) },
                onHelp = { onHelp("FOC Motor Inductance", "Measured phase inductance in microhenries (µH).") }
            )
            VescNumericParamCard(
                title = "Flux Linkage (λ)",
                unit = "mWb",
                value = draft.focFluxLinkage * 1000f,
                step = 0.2f,
                decimals = 2,
                range = 1f..100f,
                onValue = { draft = draft.copy(focFluxLinkage = it / 1000f) },
                onCurrent = { draft = draft.copy(focFluxLinkage = baseline.focFluxLinkage) },
                onDefault = { draft = draft.copy(focFluxLinkage = defaults.focFluxLinkage) },
                onHelp = { onHelp("FOC Flux Linkage", "Permanent magnet flux linkage in milliwebers (mWb).") }
            )
        }

        MotorCategory.HALL -> {
            ConfigCard("FOC Hall Sensor Table [0..7]") {
                Text(
                    "Each entry maps a 3-bit Hall state (0–7) to electrical angle index (0–200, or 255 = invalid).",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant
                )
                for (row in 0 until 2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (col in 0 until 4) {
                            val idx = row * 4 + col
                            val currentVal = draft.hallTable.getOrElse(idx) { 255 }
                            var text by remember(currentVal) { mutableStateOf(currentVal.toString()) }
                            OutlinedTextField(
                                value = text,
                                onValueChange = { s ->
                                    text = s.filter { it.isDigit() }.take(3)
                                    text.toIntOrNull()?.coerceIn(0, 255)?.let { v ->
                                        val list = draft.hallTable.toMutableList()
                                        while (list.size < 8) list.add(255)
                                        list[idx] = v
                                        draft = draft.copy(hallTable = list)
                                    }
                                },
                                label = { Text("H$idx", fontSize = 10.sp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, textAlign = TextAlign.Center),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                    }
                }
            }
        }

        MotorCategory.SETUP_INFO -> {
            VescNumericParamCard(
                title = "Motor Poles",
                unit = "poles",
                value = draft.motorPoles.toFloat(),
                step = 2f,
                decimals = 0,
                range = 2f..60f,
                onValue = { draft = draft.copy(motorPoles = it.roundToInt()) },
                onCurrent = { draft = draft.copy(motorPoles = baseline.motorPoles) },
                onDefault = { draft = draft.copy(motorPoles = defaults.motorPoles) },
                onHelp = { onHelp("Motor Poles", "Total number of rotor magnet poles. Xiaomi M365 / Pro hub motor = 30 poles (15 pole pairs).") }
            )
            VescNumericParamCard(
                title = "Wheel Diameter",
                unit = "mm",
                value = draft.wheelDiameterM * 1000f,
                step = 1f,
                decimals = 0,
                range = 150f..400f,
                onValue = { draft = draft.copy(wheelDiameterM = it / 1000f) },
                onCurrent = { draft = draft.copy(wheelDiameterM = baseline.wheelDiameterM) },
                onDefault = { draft = draft.copy(wheelDiameterM = defaults.wheelDiameterM) },
                onHelp = { onHelp("Wheel Diameter", "Loaded tire outer diameter in mm. 9.5x2.5 tire ≈ 241 mm; stock 8.5\" ≈ 216 mm.") }
            )
            VescNumericParamCard(
                title = "Battery Cells Series",
                unit = "S",
                value = draft.batteryCells.toFloat(),
                step = 1f,
                decimals = 0,
                range = 6f..20f,
                onValue = { draft = draft.copy(batteryCells = it.roundToInt()) },
                onCurrent = { draft = draft.copy(batteryCells = baseline.batteryCells) },
                onDefault = { draft = draft.copy(batteryCells = defaults.batteryCells) },
                onHelp = { onHelp("Battery Cells Series", "Number of Li-ion cells in series. Stock Xiaomi M365 / Pro = 10S.") }
            )
            VescNumericParamCard(
                title = "Battery Capacity",
                unit = "Ah",
                value = draft.batteryAh,
                step = 0.2f,
                decimals = 1,
                range = 2f..40f,
                onValue = { draft = draft.copy(batteryAh = it) },
                onCurrent = { draft = draft.copy(batteryAh = baseline.batteryAh) },
                onDefault = { draft = draft.copy(batteryAh = defaults.batteryAh) },
                onHelp = { onHelp("Battery Capacity", "Pack nominal capacity in Ah (M365 Pro 10S4P = 12.8 Ah).") }
            )
        }
    }
}

@Composable
private fun AppCfgSection(
    vm: MainViewModel,
    onHelp: (String, String) -> Unit
) {
    val liveAc by vm.ble.appConf.collectAsStateWithLifecycle()
    val defaults = remember { defaultAppConfPreview() }
    val baseline = liveAc ?: defaults
    var draft by remember(liveAc) { mutableStateOf(baseline) }
    var category by remember { mutableStateOf(AppCategory.ADC_MAPPING) }
    val cs = MaterialTheme.colorScheme

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { vm.ble.requestAppConf() },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read APP")
        }
        Button(
            onClick = {
                if (liveAc != null) {
                    vm.ble.writeAppConf(draft)
                    vm.showToast("APPCONF written to Flash")
                }
            },
            enabled = liveAc != null,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Write APP")
        }
    }

    if (liveAc == null) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cs.secondaryContainer.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Info, contentDescription = null, tint = cs.onSecondaryContainer, modifier = Modifier.size(18.dp))
                Text(
                    "Preview mode. Connect scooter & tap Read APP to edit live 476-byte APPCONF.",
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.onSecondaryContainer
                )
            }
        }
    }

    CategoryDropdown(
        label = "App Cfg Page",
        selected = category.label,
        options = AppCategory.entries.map { it.label },
        onSelect = { idx -> category = AppCategory.entries[idx] }
    )

    when (category) {
        AppCategory.GENERAL -> {
            VescEnumParamCard(
                title = "App to Use",
                options = APP_TO_USE_OPTIONS,
                selectedIndex = draft.appToUse.coerceIn(0, APP_TO_USE_OPTIONS.lastIndex),
                onSelect = { draft = draft.copy(appToUse = it) },
                onCurrent = { draft = draft.copy(appToUse = baseline.appToUse) },
                onDefault = { draft = draft.copy(appToUse = defaults.appToUse) },
                onHelp = { onHelp("App to Use", "Active control input interface. Xiaomi M365 uses ADC and UART (index 5).") }
            )
            VescNumericParamCard(
                title = "VESC Controller ID",
                unit = "ID",
                value = draft.controllerId.toFloat(),
                step = 1f,
                decimals = 0,
                range = 0f..254f,
                onValue = { draft = draft.copy(controllerId = it.roundToInt()) },
                onCurrent = { draft = draft.copy(controllerId = baseline.controllerId) },
                onDefault = { draft = draft.copy(controllerId = defaults.controllerId) },
                onHelp = { onHelp("Controller ID", "CAN bus node ID of this VESC controller.") }
            )
            VescNumericParamCard(
                title = "Timeout",
                unit = "ms",
                value = draft.timeoutMsec.toFloat(),
                step = 100f,
                decimals = 0,
                range = 100f..5000f,
                onValue = { draft = draft.copy(timeoutMsec = it.roundToInt()) },
                onCurrent = { draft = draft.copy(timeoutMsec = baseline.timeoutMsec) },
                onDefault = { draft = draft.copy(timeoutMsec = defaults.timeoutMsec) },
                onHelp = { onHelp("Timeout", "Time without valid control packets before stopping motor output.") }
            )
            VescNumericParamCard(
                title = "Timeout Brake Current",
                unit = "A",
                value = draft.timeoutBrakeCurrent,
                step = 0.5f,
                decimals = 1,
                range = 0f..20f,
                onValue = { draft = draft.copy(timeoutBrakeCurrent = it) },
                onCurrent = { draft = draft.copy(timeoutBrakeCurrent = baseline.timeoutBrakeCurrent) },
                onDefault = { draft = draft.copy(timeoutBrakeCurrent = defaults.timeoutBrakeCurrent) },
                onHelp = { onHelp("Timeout Brake Current", "Braking current applied if a communication timeout occurs (0 A = freewheel).") }
            )
        }

        AppCategory.ADC_MAPPING -> {
            VescEnumParamCard(
                title = "ADC Control Type",
                options = ADC_CTRL_TYPES,
                selectedIndex = draft.adcCtrlType.coerceIn(0, ADC_CTRL_TYPES.lastIndex),
                onSelect = { draft = draft.copy(adcCtrlType = it) },
                onCurrent = { draft = draft.copy(adcCtrlType = baseline.adcCtrlType) },
                onDefault = { draft = draft.copy(adcCtrlType = defaults.adcCtrlType) },
                onHelp = { onHelp("ADC Control Type", "Maps ADC1 (throttle) and ADC2 (brake lever) to motor current.") }
            )
            VescNumericParamCard(
                title = "Throttle Voltage Start (ADC1)",
                unit = "V",
                value = draft.adcVoltageStart,
                step = 0.02f,
                decimals = 2,
                range = 0.1f..2.0f,
                onValue = { draft = draft.copy(adcVoltageStart = it) },
                onCurrent = { draft = draft.copy(adcVoltageStart = baseline.adcVoltageStart) },
                onDefault = { draft = draft.copy(adcVoltageStart = defaults.adcVoltageStart) },
                onHelp = { onHelp("ADC1 Start Voltage", "Resting Hall throttle voltage (0% throttle).") }
            )
            VescNumericParamCard(
                title = "Throttle Voltage End (ADC1)",
                unit = "V",
                value = draft.adcVoltageEnd,
                step = 0.02f,
                decimals = 2,
                range = 1.5f..3.3f,
                onValue = { draft = draft.copy(adcVoltageEnd = it) },
                onCurrent = { draft = draft.copy(adcVoltageEnd = baseline.adcVoltageEnd) },
                onDefault = { draft = draft.copy(adcVoltageEnd = defaults.adcVoltageEnd) },
                onHelp = { onHelp("ADC1 End Voltage", "Full-pressed Hall throttle voltage (100% throttle).") }
            )
            VescNumericParamCard(
                title = "Brake Voltage Start (ADC2)",
                unit = "V",
                value = draft.adcVoltage2Start,
                step = 0.02f,
                decimals = 2,
                range = 0.1f..2.0f,
                onValue = { draft = draft.copy(adcVoltage2Start = it) },
                onCurrent = { draft = draft.copy(adcVoltage2Start = baseline.adcVoltage2Start) },
                onDefault = { draft = draft.copy(adcVoltage2Start = defaults.adcVoltage2Start) },
                onHelp = { onHelp("ADC2 Start Voltage", "Resting Hall brake lever voltage (0% regen brake).") }
            )
            VescNumericParamCard(
                title = "Brake Voltage End (ADC2)",
                unit = "V",
                value = draft.adcVoltage2End,
                step = 0.02f,
                decimals = 2,
                range = 1.5f..3.3f,
                onValue = { draft = draft.copy(adcVoltage2End = it) },
                onCurrent = { draft = draft.copy(adcVoltage2End = baseline.adcVoltage2End) },
                onDefault = { draft = draft.copy(adcVoltage2End = defaults.adcVoltage2End) },
                onHelp = { onHelp("ADC2 End Voltage", "Full-pressed Hall brake lever voltage (100% regen brake).") }
            )
        }

        AppCategory.ADC_CURVE -> {
            VescNumericParamCard(
                title = "Deadband Hysteresis",
                unit = "%",
                value = draft.adcHyst * 100f,
                step = 1f,
                decimals = 1,
                range = 0f..35f,
                onValue = { draft = draft.copy(adcHyst = it / 100f) },
                onCurrent = { draft = draft.copy(adcHyst = baseline.adcHyst) },
                onDefault = { draft = draft.copy(adcHyst = defaults.adcHyst) },
                onHelp = { onHelp("Deadband Hysteresis", "Deadzone at the start of throttle/brake travel to avoid accidental activation.") }
            )
            VescNumericParamCard(
                title = "Throttle Exponential",
                unit = "",
                value = draft.adcThrottleExp,
                step = 0.05f,
                decimals = 2,
                range = -1f..1f,
                onValue = { draft = draft.copy(adcThrottleExp = it) },
                onCurrent = { draft = draft.copy(adcThrottleExp = baseline.adcThrottleExp) },
                onDefault = { draft = draft.copy(adcThrottleExp = defaults.adcThrottleExp) },
                onHelp = { onHelp("Throttle Exponential", "Shapes low-speed throttle sensitivity. Positive = softer initial response.") }
            )
            VescNumericParamCard(
                title = "Brake Exponential",
                unit = "",
                value = draft.adcThrottleExpBrake,
                step = 0.05f,
                decimals = 2,
                range = -1f..1f,
                onValue = { draft = draft.copy(adcThrottleExpBrake = it) },
                onCurrent = { draft = draft.copy(adcThrottleExpBrake = baseline.adcThrottleExpBrake) },
                onDefault = { draft = draft.copy(adcThrottleExpBrake = defaults.adcThrottleExpBrake) },
                onHelp = { onHelp("Brake Exponential", "Shapes regen brake lever progression.") }
            )
            VescNumericParamCard(
                title = "Positive Ramping Time",
                unit = "s",
                value = draft.adcRampTimePos,
                step = 0.05f,
                decimals = 2,
                range = 0f..2f,
                onValue = { draft = draft.copy(adcRampTimePos = it) },
                onCurrent = { draft = draft.copy(adcRampTimePos = baseline.adcRampTimePos) },
                onDefault = { draft = draft.copy(adcRampTimePos = defaults.adcRampTimePos) },
                onHelp = { onHelp("Positive Ramping Time", "Smooths sudden throttle application over the given seconds.") }
            )
            VescNumericParamCard(
                title = "Negative Ramping Time",
                unit = "s",
                value = draft.adcRampTimeNeg,
                step = 0.05f,
                decimals = 2,
                range = 0f..2f,
                onValue = { draft = draft.copy(adcRampTimeNeg = it) },
                onCurrent = { draft = draft.copy(adcRampTimeNeg = baseline.adcRampTimeNeg) },
                onDefault = { draft = draft.copy(adcRampTimeNeg = defaults.adcRampTimeNeg) },
                onHelp = { onHelp("Negative Ramping Time", "Smooths throttle release over the given seconds.") }
            )
            VescBoolParamCard(
                title = "ADC Input Filter",
                checked = draft.adcUseFilter,
                onChange = { draft = draft.copy(adcUseFilter = it) },
                onHelp = { onHelp("ADC Input Filter", "Applies low-pass filtering to Hall throttle and brake signals to suppress electrical noise.") }
            )
            VescBoolParamCard(
                title = "Safe Start",
                checked = draft.adcSafeStart,
                onChange = { draft = draft.copy(adcSafeStart = it) },
                onHelp = { onHelp("Safe Start", "Requires throttle to be released to 0% before motor engages after boot or fault.") }
            )
        }
    }
}

@Composable
private fun OpenMiSection(
    vm: MainViewModel,
    onHelp: (String, String) -> Unit
) {
    val openMi by vm.ble.openMi.collectAsStateWithLifecycle()
    var draft by remember(openMi) { mutableStateOf(openMi) }
    val cs = MaterialTheme.colorScheme

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { vm.ble.sendTerminalCmd("mode") },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Read OpenMi")
        }
        Button(
            onClick = {
                vm.ble.saveOpenMiSettings(draft)
                vm.showToast("OpenMi saved to Flash")
            },
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Save Flash")
        }
    }

    VescNumericParamCard(
        title = "Eco Speed Limit",
        unit = "km/h",
        value = draft.ecoKmh.toFloat(),
        step = 1f,
        decimals = 0,
        range = 5f..35f,
        onValue = { draft = draft.copy(ecoKmh = it.roundToInt()) },
        onCurrent = { draft = draft.copy(ecoKmh = openMi.ecoKmh) },
        onDefault = { draft = draft.copy(ecoKmh = 16) },
        onHelp = { onHelp("Eco Speed", "Maximum speed in ECO mode.") }
    )
    VescNumericParamCard(
        title = "Eco Battery Current",
        unit = "A",
        value = draft.ecoAmp.toFloat(),
        step = 1f,
        decimals = 0,
        range = 5f..30f,
        onValue = { draft = draft.copy(ecoAmp = it.roundToInt()) },
        onCurrent = { draft = draft.copy(ecoAmp = openMi.ecoAmp) },
        onDefault = { draft = draft.copy(ecoAmp = 13) },
        onHelp = { onHelp("Eco Battery Current", "SHFW-style per-mode battery current cap in ECO mode.") }
    )
    VescNumericParamCard(
        title = "Drive Speed Limit",
        unit = "km/h",
        value = draft.driveKmh.toFloat(),
        step = 1f,
        decimals = 0,
        range = 10f..40f,
        onValue = { draft = draft.copy(driveKmh = it.roundToInt()) },
        onCurrent = { draft = draft.copy(driveKmh = openMi.driveKmh) },
        onDefault = { draft = draft.copy(driveKmh = 25) },
        onHelp = { onHelp("Drive Speed", "Maximum speed in DRIVE mode.") }
    )
    VescNumericParamCard(
        title = "Drive Battery Current",
        unit = "A",
        value = draft.driveAmp.toFloat(),
        step = 1f,
        decimals = 0,
        range = 8f..32f,
        onValue = { draft = draft.copy(driveAmp = it.roundToInt()) },
        onCurrent = { draft = draft.copy(driveAmp = openMi.driveAmp) },
        onDefault = { draft = draft.copy(driveAmp = 20) },
        onHelp = { onHelp("Drive Battery Current", "Per-mode battery current cap in DRIVE mode.") }
    )
    VescNumericParamCard(
        title = "Sport Battery Current",
        unit = "A",
        value = draft.sportAmp.toFloat(),
        step = 1f,
        decimals = 0,
        range = 10f..35f,
        onValue = { draft = draft.copy(sportAmp = it.roundToInt()) },
        onCurrent = { draft = draft.copy(sportAmp = openMi.sportAmp) },
        onDefault = { draft = draft.copy(sportAmp = 28) },
        onHelp = { onHelp("Sport Battery Current", "Full battery current allowance in SPORT mode.") }
    )
    VescNumericParamCard(
        title = "Kickstart Min Speed",
        unit = "km/h",
        value = draft.kickstartKmh.toFloat(),
        step = 1f,
        decimals = 0,
        range = 0f..8f,
        onValue = { draft = draft.copy(kickstartKmh = it.roundToInt()) },
        onCurrent = { draft = draft.copy(kickstartKmh = openMi.kickstartKmh) },
        onDefault = { draft = draft.copy(kickstartKmh = 3) },
        onHelp = { onHelp("Kickstart", "Minimum push speed required before throttle activates (0 = zero-start).") }
    )

    ConfigCard("Cruise Control") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0 to "Off", 1 to "Time Hold", 2 to "Double-Tap").forEach { (id, lbl) ->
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
    }
    VescNumericParamCard(
        title = "Cruise Hold Delay",
        unit = "s",
        value = draft.cruiseDelaySec.toFloat(),
        step = 1f,
        decimals = 0,
        range = 1f..8f,
        onValue = { draft = draft.copy(cruiseDelaySec = it.roundToInt()) },
        onCurrent = { draft = draft.copy(cruiseDelaySec = openMi.cruiseDelaySec) },
        onDefault = { draft = draft.copy(cruiseDelaySec = 1) },
        onHelp = { onHelp("Cruise Delay", "Hold duration in seconds before cruise engages in Time Hold mode.") }
    )
    VescBoolParamCard(
        title = "Beep on Cruise Engage",
        checked = draft.cruiseBeep,
        onChange = { draft = draft.copy(cruiseBeep = it) },
        onHelp = { onHelp("Cruise Beep", "Plays a dashboard buzzer chime when cruise control locks speed.") }
    )
}

@Composable
private fun ProfilesSection(vm: MainViewModel) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val mc by vm.ble.mcConf.collectAsStateWithLifecycle()
    val cs = MaterialTheme.colorScheme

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

// =====================================================================
// Reusable Pro VESC Parameter Editor Components (M3 Expressive Style)
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdown(
    label: String,
    selected: String,
    options: List<String>,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                .fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            singleLine = true
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEachIndexed { idx, opt ->
                DropdownMenuItem(
                    text = { Text(opt) },
                    onClick = {
                        onSelect(idx)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun VescNumericParamCard(
    title: String,
    unit: String,
    value: Float,
    step: Float,
    decimals: Int,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
    onCurrent: () -> Unit,
    onDefault: () -> Unit,
    onHelp: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val fmt = "%.${decimals}f"
    var text by remember(value) { mutableStateOf(String.format(fmt, value)) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )
                if (unit.isNotBlank()) {
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        color = cs.primary
                    )
                }
            }

            // Stepper [-] [Editable Numeric Input] [+]
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val minusInt = remember { MutableInteractionSource() }
                FilledTonalIconButton(
                    onClick = { onValue((value - step).coerceIn(range.start, range.endInclusive)) },
                    interactionSource = minusInt,
                    modifier = Modifier
                        .size(44.dp)
                        .tactilePressScale(minusInt, 0.92f)
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease")
                }

                OutlinedTextField(
                    value = text,
                    onValueChange = { s ->
                        text = s
                        s.replace(',', '.').toFloatOrNull()?.let { parsed ->
                            onValue(parsed.coerceIn(range.start, range.endInclusive))
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                )

                val plusInt = remember { MutableInteractionSource() }
                FilledTonalIconButton(
                    onClick = { onValue((value + step).coerceIn(range.start, range.endInclusive)) },
                    interactionSource = plusInt,
                    modifier = Modifier
                        .size(44.dp)
                        .tactilePressScale(plusInt, 0.92f)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Increase")
                }
            }

            // VESC Tool Action Row: Current | Default | Help
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ParamActionChip("Current", Modifier.weight(1f), onCurrent)
                ParamActionChip("Default", Modifier.weight(1f), onDefault)
                ParamActionChip("Help", Modifier.weight(1f), onHelp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VescEnumParamCard(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onCurrent: () -> Unit,
    onDefault: () -> Unit,
    onHelp: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface
            )

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded },
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = options.getOrElse(selectedIndex) { "Option $selectedIndex" },
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled = true)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEachIndexed { idx, opt ->
                        DropdownMenuItem(
                            text = { Text(opt) },
                            onClick = {
                                onSelect(idx)
                                expanded = false
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ParamActionChip("Current", Modifier.weight(1f), onCurrent)
                ParamActionChip("Default", Modifier.weight(1f), onDefault)
                ParamActionChip("Help", Modifier.weight(1f), onHelp)
            }
        }
    }
}

@Composable
private fun VescBoolParamCard(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    onHelp: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = cs.onSurface)
                IconButton(onClick = onHelp, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = "Help", modifier = Modifier.size(16.dp), tint = cs.onSurfaceVariant)
                }
            }
            Switch(checked = checked, onCheckedChange = onChange)
        }
    }
}

@Composable
private fun ParamActionChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(cs.surfaceContainerHighest)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = cs.onSurfaceVariant
        )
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
