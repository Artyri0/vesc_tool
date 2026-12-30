package com.openmi.ride

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmi.ride.ble.VescBleClient
import com.openmi.ride.data.RideProfile
import com.openmi.ride.data.ThemeMode
import com.openmi.ride.data.UserPrefs
import com.openmi.ride.data.UserPrefsRepository
import com.openmi.ride.location.HeatMetric
import com.openmi.ride.location.RideTracker
import com.openmi.ride.ui.theme.AccentPreset
import com.openmi.ride.ui.screens.TripCounter
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val ble = VescBleClient(application)
    val tracker = RideTracker(application)
    private val prefsRepo = UserPrefsRepository(application)

    val userPrefs: StateFlow<UserPrefs> = prefsRepo.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = UserPrefs()
    )

    private val _heatMetric = MutableStateFlow(HeatMetric.SPEED)
    val heatMetric: StateFlow<HeatMetric> = _heatMetric.asStateFlow()

    private val _darkMap = MutableStateFlow(true)
    val darkMap: StateFlow<Boolean> = _darkMap.asStateFlow()

    private val _tilt3D = MutableStateFlow(true)
    val tilt3D: StateFlow<Boolean> = _tilt3D.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    val startTimeMs: Long = System.currentTimeMillis()
    private val _tripKm = MutableStateFlow(0f)
    val tripKm = _tripKm.asStateFlow()

    init {
        viewModelScope.launch {
            val trip = TripCounter()
            ble.values.collect { v ->
                tracker.updateTelemetry(v)
                if (v.timestampMs > 0L) _tripKm.value = trip.record(v.distanceKm)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { prefsRepo.setAccentPreset(preset) }
    fun setPreferredDevice(mac: String, name: String) = viewModelScope.launch {
        prefsRepo.setPreferredDevice(mac, name)
        showToast("Preferred: $name")
    }

    fun setHeatMetric(metric: HeatMetric) { _heatMetric.update { metric } }
    fun toggleDarkMap() { _darkMap.update { !it } }
    fun toggleTilt3D() { _tilt3D.update { !it } }
    fun showToast(msg: String) { _toastMessage.value = msg }
    fun clearToast() { _toastMessage.value = null }

    fun applyProfile(profile: RideProfile) {
        val mc = ble.mcConf.value
        if (mc != null) {
            val updated = mc.copy(
                motorCurrentMax = profile.motorMaxA,
                batteryCurrentMax = profile.battMaxA,
                fwCurrentMax = profile.fwMaxA,
                fwDutyStart = profile.fwDutyPct / 100f
            )
            ble.writeMcConf(updated)
        }
        val om = ble.openMi.value.copy(
            sportKmh = profile.speedLimitKmh,
            sportAmp = profile.battMaxA.toInt()
        )
        ble.saveOpenMiSettings(om)
        showToast("Profile '${profile.name}' applied")
    }

    fun addProfile(profile: RideProfile) = viewModelScope.launch {
        val updated = userPrefs.value.profiles + profile
        prefsRepo.saveProfiles(updated)
        showToast("Profile '${profile.name}' saved")
    }

    fun deleteProfile(id: String) = viewModelScope.launch {
        val updated = userPrefs.value.profiles.filterNot { it.id == id }
        prefsRepo.saveProfiles(updated)
    }

    fun backupConfigsToLocal(): String {
        val dir = File(getApplication<Application>().getExternalFilesDir(null), "backups").apply { mkdirs() }
        var count = 0
        ble.mcConf.value?.rawPayload?.let {
            File(dir, "mcconf_backup.bin").writeBytes(it)
            count++
        }
        ble.appConf.value?.rawPayload?.let {
            File(dir, "appconf_backup.bin").writeBytes(it)
            count++
        }
        val msg = if (count > 0) "Backed up $count configs to ${dir.name}/" else "Read configs from scooter first"
        showToast(msg)
        return msg
    }

    override fun onCleared() {
        ble.disconnect()
        tracker.stopGps()
        super.onCleared()
    }
}
