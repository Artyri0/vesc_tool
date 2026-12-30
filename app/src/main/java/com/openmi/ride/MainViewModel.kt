package com.openmi.ride

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmi.ride.ble.VescBleClient
import com.openmi.ride.location.HeatMetric
import com.openmi.ride.location.RideTracker
import com.openmi.ride.ui.theme.AccentPreset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val ble = VescBleClient(application)
    val tracker = RideTracker(application)

    private val _darkTheme = MutableStateFlow(true)
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    private val _accentPreset = MutableStateFlow(AccentPreset.DYNAMIC)
    val accentPreset: StateFlow<AccentPreset> = _accentPreset.asStateFlow()

    private val _heatMetric = MutableStateFlow(HeatMetric.SPEED)
    val heatMetric: StateFlow<HeatMetric> = _heatMetric.asStateFlow()

    private val _darkMap = MutableStateFlow(true)
    val darkMap: StateFlow<Boolean> = _darkMap.asStateFlow()

    private val _tilt3D = MutableStateFlow(true)
    val tilt3D: StateFlow<Boolean> = _tilt3D.asStateFlow()

    init {
        viewModelScope.launch {
            ble.values.collect { v ->
                tracker.updateTelemetry(v)
            }
        }
    }

    fun setDarkTheme(dark: Boolean) { _darkTheme.value = dark }
    fun setAccentPreset(preset: AccentPreset) { _accentPreset.value = preset }
    fun setHeatMetric(metric: HeatMetric) { _heatMetric.value = metric }
    fun toggleDarkMap() { _darkMap.value = !_darkMap.value }
    fun toggleTilt3D() { _tilt3D.value = !_tilt3D.value }

    override fun onCleared() {
        ble.disconnect()
        tracker.stopGps()
        super.onCleared()
    }
}
