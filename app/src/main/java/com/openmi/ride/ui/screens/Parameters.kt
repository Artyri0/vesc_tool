package com.openmi.ride.ui.screens

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.openmi.ride.R
import com.openmi.ride.vesc.AppConfPatch
import com.openmi.ride.vesc.McConfPatch
import com.openmi.ride.vesc.OpenMiSettings
import java.util.Locale

internal sealed interface Control
internal data class NumberControl(
    val unit: String,
    val step: Float,
    val decimals: Int,
    val range: ClosedFloatingPointRange<Float>
) : Control {
    fun format(value: Float): String = String.format(Locale.ROOT, "%.${decimals}f", value)
    fun parse(input: String): Float? {
        val text = input.trim().replace(',', '.')
        if (!text.matches(decimal) || text.substringAfter('.', "").length > decimals) return null
        return text.toFloatOrNull()?.takeIf { it.isFinite() && it in range }
    }

    private companion object {
        val decimal = Regex("""-?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)""")
    }
}
internal data class Choice(@ArrayRes val items: Int) : Control
internal data object Toggle : Control

// A field changes only its property on the current patch. The source bytes always
// belong to the connected controller, including when restoring one firmware default.
internal class Parameter<T>(
    @StringRes val label: Int,
    @StringRes val help: Int,
    val icon: ImageVector,
    val control: Control,
    val sourceLine: Int?,
    val read: (T) -> Float,
    val edit: (T, Float) -> T
)

internal class ModeLimits<T>(
    @StringRes val label: Int,
    val speed: Parameter<T>,
    val current: Parameter<T>
)

internal class Page<T>(
    @StringRes val name: Int,
    val fields: List<Parameter<T>>,
    val modes: List<ModeLimits<T>> = emptyList()
)

internal val motorPages = listOf(
    Page<McConfPatch>(R.string.page_general, listOf(
        Parameter(R.string.param_motor_type, R.string.help_motor_type, Icons.Rounded.ElectricScooter,
            Choice(R.array.motor_types), 37,
            { it.motorType.toFloat() }, { base, n -> base.copy(motorType = n.toInt()) }),
        Parameter(R.string.param_sensor_mode, R.string.help_sensor_mode, Icons.Rounded.Sensors,
            Choice(R.array.sensors), 62,
            { it.sensorMode.toFloat() }, { base, n -> base.copy(sensorMode = n.toInt()) }),
        Parameter(R.string.param_foc_sensor_mode, R.string.help_foc_sensor_mode, Icons.Rounded.Explore,
            Choice(R.array.foc_sensors), 1284,
            { it.focSensorMode.toFloat() }, { base, n -> base.copy(focSensorMode = n.toInt()) })
    )),
    Page<McConfPatch>(R.string.page_limits, listOf(
        Parameter(R.string.param_l_current_max, R.string.help_l_current_max, Icons.Rounded.ElectricBolt,
            NumberControl("A", 1f, 1, 5f..80f), 77,
            { it.motorCurrentMax }, { base, n -> base.copy(motorCurrentMax = n) }),
        Parameter(R.string.param_l_current_min, R.string.help_l_current_min, Icons.Rounded.ElectricBolt,
            NumberControl("A", 1f, 1, -65f..-5f), 99,
            { it.motorCurrentMin }, { base, n -> base.copy(motorCurrentMin = n) }),
        Parameter(R.string.param_l_in_current_max, R.string.help_l_in_current_max, Icons.Rounded.BatteryChargingFull,
            NumberControl("A", 1f, 1, 5f..40f), 121,
            { it.batteryCurrentMax }, { base, n -> base.copy(batteryCurrentMax = n) }),
        Parameter(R.string.param_l_in_current_min, R.string.help_l_in_current_min, Icons.Rounded.BatteryChargingFull,
            NumberControl("A", 1f, 1, -25f..-1f), 143,
            { it.batteryCurrentMin }, { base, n -> base.copy(batteryCurrentMin = n) }),
        Parameter(R.string.param_l_abs_current_max, R.string.help_l_abs_current_max, Icons.Rounded.WarningAmber,
            NumberControl("A", 5f, 1, 40f..160f), 211,
            { it.absCurrentMax }, { base, n -> base.copy(absCurrentMax = n) }),
        Parameter(R.string.param_l_max_duty, R.string.help_l_max_duty, Icons.Rounded.Speed,
            NumberControl("%", 1f, 1, 50f..100f), 625,
            { it.maxDuty * 100f }, { base, n -> base.copy(maxDuty = n / 100f) }),
        Parameter(R.string.param_l_duty_start, R.string.help_l_duty_start, Icons.Rounded.Speed,
            NumberControl("%", 1f, 1, 70f..100f), 739,
            { it.dutyStart * 100f }, { base, n -> base.copy(dutyStart = n / 100f) })
    )),
    Page<McConfPatch>(R.string.page_temperature, listOf(
        Parameter(R.string.param_l_battery_cut_start, R.string.help_l_battery_cut_start, Icons.Rounded.BatteryAlert,
            NumberControl("V", 0.5f, 2, 28f..36f), 387,
            { it.batteryCutStart }, { base, n -> base.copy(batteryCutStart = n) }),
        Parameter(R.string.param_l_battery_cut_end, R.string.help_l_battery_cut_end, Icons.Rounded.BatteryAlert,
            NumberControl("V", 0.5f, 2, 26f..33f), 409,
            { it.batteryCutEnd }, { base, n -> base.copy(batteryCutEnd = n) }),
        Parameter(R.string.param_l_temp_fet_start, R.string.help_l_temp_fet_start, Icons.Rounded.Thermostat,
            NumberControl("°C", 1f, 1, 45f..85f), 501,
            { it.tempFetStart }, { base, n -> base.copy(tempFetStart = n) }),
        Parameter(R.string.param_l_temp_fet_end, R.string.help_l_temp_fet_end, Icons.Rounded.Thermostat,
            NumberControl("°C", 1f, 1, 55f..95f), 521,
            { it.tempFetEnd }, { base, n -> base.copy(tempFetEnd = n) }),
        Parameter(R.string.param_l_temp_motor_start, R.string.help_l_temp_motor_start, Icons.Rounded.DeviceThermostat,
            NumberControl("°C", 1f, 1, 60f..110f), 541,
            { it.tempMotorStart }, { base, n -> base.copy(tempMotorStart = n) }),
        Parameter(R.string.param_l_temp_motor_end, R.string.help_l_temp_motor_end, Icons.Rounded.DeviceThermostat,
            NumberControl("°C", 1f, 1, 70f..125f), 561,
            { it.tempMotorEnd }, { base, n -> base.copy(tempMotorEnd = n) })
    )),
    Page<McConfPatch>(R.string.page_foc, listOf(
        Parameter(R.string.param_foc_fw_current_max, R.string.help_foc_fw_current_max, Icons.Rounded.ElectricBolt,
            NumberControl("A", 0.5f, 1, 0f..20f), 2885,
            { it.fwCurrentMax }, { base, n -> base.copy(fwCurrentMax = n) }),
        Parameter(R.string.param_foc_fw_duty_start, R.string.help_foc_fw_duty_start, Icons.Rounded.Speed,
            NumberControl("%", 1f, 1, 60f..97f), 2907,
            { it.fwDutyStart * 100f }, { base, n -> base.copy(fwDutyStart = n / 100f) }),
        Parameter(R.string.param_foc_fw_ramp_time, R.string.help_foc_fw_ramp_time, Icons.Rounded.Timer,
            NumberControl("s", 0.05f, 2, 0.05f..1.5f), 2973,
            { it.fwRampTime }, { base, n -> base.copy(fwRampTime = n) }),
        Parameter(R.string.param_foc_motor_r, R.string.help_foc_motor_r, Icons.Rounded.Cable,
            NumberControl("Ω", 0.005f, 4, 0.01f..2f), 1429,
            { it.focMotorR }, { base, n -> base.copy(focMotorR = n) }),
        Parameter(R.string.param_foc_motor_l, R.string.help_foc_motor_l, Icons.Rounded.Waves,
            NumberControl("µH", 5f, 1, 10f..2000f), 1385,
            { it.focMotorL * 1_000_000f }, { base, n -> base.copy(focMotorL = n / 1_000_000f) }),
        Parameter(R.string.param_foc_motor_flux_linkage, R.string.help_foc_motor_flux_linkage, Icons.Rounded.Explore,
            NumberControl("mWb", 0.2f, 2, 1f..100f), 1451,
            { it.focFluxLinkage * 1_000f }, { base, n -> base.copy(focFluxLinkage = n / 1_000f) })
    )),
    Page<McConfPatch>(R.string.page_hall, List(8) { i ->
        Parameter(R.string.param_foc_hall_table, R.string.help_foc_hall_table, Icons.Rounded.Sensors,
            NumberControl("", 1f, 0, 0f..255f), 1827 + 20 * i,
            { it.hallTable[i].toFloat() }, { base, n -> base.copy(hallTable = base.hallTable.toMutableList().apply { this[i] = n.toInt() }) })
    }),
    Page<McConfPatch>(R.string.page_setup, listOf(
        Parameter(R.string.param_si_motor_poles, R.string.help_si_motor_poles, Icons.Rounded.SettingsSuggest,
            NumberControl("", 2f, 0, 2f..60f), 4119,
            { it.motorPoles.toFloat() }, { base, n -> base.copy(motorPoles = n.toInt()) }),
        Parameter(R.string.param_si_wheel_diameter, R.string.help_si_wheel_diameter, Icons.Rounded.TripOrigin,
            NumberControl("mm", 1f, 0, 150f..400f), 4163,
            { it.wheelDiameterM * 1_000f }, { base, n -> base.copy(wheelDiameterM = n / 1_000f) }),
        Parameter(R.string.param_si_battery_cells, R.string.help_si_battery_cells, Icons.Rounded.BatteryFull,
            NumberControl("S", 1f, 0, 6f..20f), 4210,
            { it.batteryCells.toFloat() }, { base, n -> base.copy(batteryCells = n.toInt()) }),
        Parameter(R.string.param_si_battery_ah, R.string.help_si_battery_ah, Icons.Rounded.BatteryChargingFull,
            NumberControl("Ah", 0.2f, 1, 2f..40f), 4231,
            { it.batteryAh }, { base, n -> base.copy(batteryAh = n) })
    )),
)

internal val appPages = listOf(
    Page<AppConfPatch>(R.string.page_general, listOf(
        Parameter(R.string.param_app_to_use, R.string.help_app_to_use, Icons.Rounded.Apps,
            Choice(R.array.app_types), 463,
            { it.appToUse.toFloat() }, { base, n -> base.copy(appToUse = n.toInt()) }),
        Parameter(R.string.param_controller_id, R.string.help_controller_id, Icons.Rounded.Tag,
            NumberControl("", 1f, 0, 0f..254f), 4,
            { it.controllerId.toFloat() }, { base, n -> base.copy(controllerId = n.toInt()) }),
        Parameter(R.string.param_timeout_msec, R.string.help_timeout_msec, Icons.Rounded.Timer,
            NumberControl("ms", 100f, 0, 100f..5000f), 35,
            { it.timeoutMsec.toFloat() }, { base, n -> base.copy(timeoutMsec = n.toInt()) }),
        Parameter(R.string.param_timeout_brake_current, R.string.help_timeout_brake_current, Icons.Rounded.ElectricBolt,
            NumberControl("A", 0.5f, 1, 0f..20f), 55,
            { it.timeoutBrakeCurrent }, { base, n -> base.copy(timeoutBrakeCurrent = n) })
    )),
    Page<AppConfPatch>(R.string.page_adc, listOf(
        Parameter(R.string.param_adc_ctrl_type, R.string.help_adc_ctrl_type, Icons.Rounded.Tune,
            Choice(R.array.adc_types), 964,
            { it.adcCtrlType.toFloat() }, { base, n -> base.copy(adcCtrlType = n.toInt()) }),
        Parameter(R.string.param_adc_voltage_start, R.string.help_adc_voltage_start, Icons.Rounded.ElectricBolt,
            NumberControl("V", 0.02f, 2, 0.1f..2f), 1056,
            { it.adcVoltageStart }, { base, n -> base.copy(adcVoltageStart = n) }),
        Parameter(R.string.param_adc_voltage_end, R.string.help_adc_voltage_end, Icons.Rounded.ElectricBolt,
            NumberControl("V", 0.02f, 2, 1.5f..3.3f), 1078,
            { it.adcVoltageEnd }, { base, n -> base.copy(adcVoltageEnd = n) }),
        Parameter(R.string.param_adc_voltage_center, R.string.help_adc_voltage_center, Icons.Rounded.CenterFocusStrong,
            NumberControl("V", 0.02f, 2, 0f..3.3f), 1144,
            { it.adcVoltageCenter }, { base, n -> base.copy(adcVoltageCenter = n) }),
        Parameter(R.string.param_adc_voltage2_start, R.string.help_adc_voltage2_start, Icons.Rounded.ElectricBolt,
            NumberControl("V", 0.02f, 2, 0.1f..2f), 1168,
            { it.adcVoltage2Start }, { base, n -> base.copy(adcVoltage2Start = n) }),
        Parameter(R.string.param_adc_voltage2_end, R.string.help_adc_voltage2_end, Icons.Rounded.ElectricBolt,
            NumberControl("V", 0.02f, 2, 1.5f..3.3f), 1190,
            { it.adcVoltage2End }, { base, n -> base.copy(adcVoltage2End = n) })
    )),
    Page<AppConfPatch>(R.string.page_curve, listOf(
        Parameter(R.string.param_adc_hyst, R.string.help_adc_hyst, Icons.Rounded.Tune,
            NumberControl("%", 1f, 1, 0f..35f), 1034,
            { it.adcHyst * 100f }, { base, n -> base.copy(adcHyst = n / 100f) }),
        Parameter(R.string.param_adc_throttle_exp, R.string.help_adc_throttle_exp, Icons.AutoMirrored.Rounded.ShowChart,
            NumberControl("", 0.05f, 2, -1f..1f), 1308,
            { it.adcThrottleExp }, { base, n -> base.copy(adcThrottleExp = n) }),
        Parameter(R.string.param_adc_throttle_exp_brake, R.string.help_adc_throttle_exp_brake, Icons.AutoMirrored.Rounded.ShowChart,
            NumberControl("", 0.05f, 2, -1f..1f), 1341,
            { it.adcThrottleExpBrake }, { base, n -> base.copy(adcThrottleExpBrake = n) }),
        Parameter(R.string.param_adc_ramp_time_pos, R.string.help_adc_ramp_time_pos, Icons.AutoMirrored.Rounded.TrendingUp,
            NumberControl("s", 0.05f, 2, 0f..2f), 1406,
            { it.adcRampTimePos }, { base, n -> base.copy(adcRampTimePos = n) }),
        Parameter(R.string.param_adc_ramp_time_neg, R.string.help_adc_ramp_time_neg, Icons.AutoMirrored.Rounded.TrendingDown,
            NumberControl("s", 0.05f, 2, 0f..2f), 1428,
            { it.adcRampTimeNeg }, { base, n -> base.copy(adcRampTimeNeg = n) }),
        Parameter(R.string.param_adc_use_filter, R.string.help_adc_use_filter, Icons.Rounded.FilterAlt,
            Toggle, 1212,
            { if (it.adcUseFilter) 1f else 0f }, { base, n -> base.copy(adcUseFilter = n != 0f) }),
        Parameter(R.string.param_adc_safe_start, R.string.help_adc_safe_start, Icons.Rounded.Shield,
            Toggle, 1224,
            { if (it.adcSafeStart) 1f else 0f }, { base, n -> base.copy(adcSafeStart = n != 0f) })
    )),
)

internal val openmiPages = listOf(
    Page<OpenMiSettings>(R.string.page_openmi, listOf(
        Parameter(R.string.param_kick, R.string.help_kick, Icons.AutoMirrored.Rounded.DirectionsRun,
            NumberControl("km/h", 1f, 0, 0f..8f), null,
            { it.kickstartKmh.toFloat() }, { base, n -> base.copy(kickstartKmh = n.toInt()) }),
        Parameter(R.string.param_cruise, R.string.help_cruise, Icons.Rounded.Speed,
            Choice(R.array.cruise_modes), null,
            { it.cruiseMode.toFloat() }, { base, n -> base.copy(cruiseMode = n.toInt()) }),
        Parameter(R.string.param_delay, R.string.help_delay, Icons.Rounded.Timer,
            NumberControl("s", 1f, 0, 1f..8f), null,
            { it.cruiseDelaySec.toFloat() }, { base, n -> base.copy(cruiseDelaySec = n.toInt()) }),
        Parameter(R.string.param_beep, R.string.help_beep, Icons.AutoMirrored.Rounded.VolumeUp,
            Toggle, null,
            { if (it.cruiseBeep) 1f else 0f }, { base, n -> base.copy(cruiseBeep = n != 0f) })
    ), modes = listOf(
        ModeLimits(R.string.eco,
            Parameter(R.string.param_eco_kmh, R.string.help_eco_kmh, Icons.Rounded.Eco,
                NumberControl("km/h", 1f, 0, 5f..35f), null,
                { it.ecoKmh.toFloat() }, { base, n -> base.copy(ecoKmh = n.toInt()) }),
            Parameter(R.string.param_eco_amp, R.string.help_eco_amp, Icons.Rounded.Eco,
                NumberControl("A", 1f, 0, 5f..30f), null,
                { it.ecoAmp.toFloat() }, { base, n -> base.copy(ecoAmp = n.toInt()) })
        ),
        ModeLimits(R.string.drive,
            Parameter(R.string.param_drive_kmh, R.string.help_drive_kmh, Icons.Rounded.ElectricScooter,
                NumberControl("km/h", 1f, 0, 10f..40f), null,
                { it.driveKmh.toFloat() }, { base, n -> base.copy(driveKmh = n.toInt()) }),
            Parameter(R.string.param_drive_amp, R.string.help_drive_amp, Icons.Rounded.ElectricScooter,
                NumberControl("A", 1f, 0, 8f..32f), null,
                { it.driveAmp.toFloat() }, { base, n -> base.copy(driveAmp = n.toInt()) })
        ),
        ModeLimits(R.string.sport,
            Parameter(R.string.param_sport_kmh, R.string.help_sport_kmh, Icons.Rounded.Speed,
                NumberControl("km/h", 1f, 0, 5f..1337f), null,
                { it.sportKmh.toFloat() }, { base, n -> base.copy(sportKmh = n.toInt()) }),
            Parameter(R.string.param_sport_amp, R.string.help_sport_amp, Icons.Rounded.Speed,
                NumberControl("A", 1f, 0, 10f..35f), null,
                { it.sportAmp.toFloat() }, { base, n -> base.copy(sportAmp = n.toInt()) })
        ),
    )),
)
