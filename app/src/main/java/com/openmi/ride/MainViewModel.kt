package com.openmi.ride

import android.app.Application
import android.net.Uri
import com.openmi.ride.location.RideLog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openmi.ride.data.RideProfile
import com.openmi.ride.data.ThemeMode
import com.openmi.ride.location.HeatMetric
import com.openmi.ride.ui.theme.AccentPreset
import com.openmi.ride.service.RideService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.io.File

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val session = (application as OpenMiApp).session
    val ble = session.ble
    val tracker = session.tracker
    private val prefsRepo = session.prefsRepo
    val userPrefs = session.preferences
    val tripKm = session.tripKm
    val autoConnected = session.linkActive.asStateFlow()

    private val _heatMetric = MutableStateFlow(HeatMetric.SPEED)
    val heatMetric: StateFlow<HeatMetric> = _heatMetric.asStateFlow()

    private val _darkMap = MutableStateFlow(true)
    val darkMap: StateFlow<Boolean> = _darkMap.asStateFlow()

    private val _tilt3D = MutableStateFlow(true)
    val tilt3D: StateFlow<Boolean> = _tilt3D.asStateFlow()

    private val _toastMessage = session.error
    val toastMessage = _toastMessage.asStateFlow()

    init { session.hasActivity = true }

    fun setAutoConnect(enabled: Boolean) = viewModelScope.launch {
        val app = getApplication<Application>()
        if (enabled) RideService.startLink(app) else RideService.stopLink(app)
    }

    fun disconnect() {
        if (session.linkActive.value) RideService.stopLink(getApplication())
        ble.disconnect()
    }

    fun record() = RideService.toggleRecording(getApplication())

    fun exportLog(name: String, uri: Uri) = viewModelScope.launch {
        val app = getApplication<Application>()
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val folder = RideLog.sessions(tracker.logRoot).first { it.name == name }
                val stream = requireNotNull(app.contentResolver.openOutputStream(uri, "w"))
                RideLog.export(folder, stream)
            }.isSuccess
        }
        showToast(app.getString(if (ok) R.string.archive_saved else R.string.archive_failed))
    }

    suspend fun loadRoute(folder: File) = withContext(Dispatchers.IO) {
        runCatching { tracker.loadCsvText(folder.resolve(RideLog.ROUTE).readText()) }.getOrDefault(false)
    }

    suspend fun loadPreviewRoute(preview: com.openmi.ride.location.RidePreview) = withContext(Dispatchers.IO) {
        val file = preview.gpsFile ?: preview.sourceFolder?.resolve(RideLog.ROUTE) ?: return@withContext false
        runCatching { tracker.loadCsvText(file.readText()) }.getOrDefault(false)
    }

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    fun setAccentPreset(preset: AccentPreset) = viewModelScope.launch { prefsRepo.setAccentPreset(preset) }
    fun setSpeedDisplay(signed: Boolean, gps: Boolean) = viewModelScope.launch {
        prefsRepo.setSpeedDisplay(signed, gps)
    }
    fun setPreferredDevice(mac: String, name: String) = viewModelScope.launch {
        if (mac != userPrefs.value.preferredMac && session.linkActive.value) {
            RideService.stopLink(getApplication())
        }
        prefsRepo.setPreferredDevice(mac, name)
        showToast(if (mac.isBlank()) getApplication<Application>().getString(R.string.preferred_removed)
            else getApplication<Application>().getString(R.string.preferred_saved, name))
    }

    fun setHeatMetric(metric: HeatMetric) { _heatMetric.update { metric } }
    fun toggleDarkMap() { _darkMap.update { !it } }
    fun toggleTilt3D() { _tilt3D.update { !it } }
    fun showToast(msg: String) { _toastMessage.value = msg }
    fun clearToast() { _toastMessage.value = null }

    fun applyProfile(profile: RideProfile) {
        val mc = ble.mcConf.value ?: return
        val updated = mc.copy(
            motorCurrentMax = profile.motorMaxA,
            batteryCurrentMax = profile.battMaxA,
            fwCurrentMax = profile.fwMaxA,
            fwDutyStart = profile.fwDutyPct / 100f
        )
        val modes = ble.openMi.value.copy(
            sportKmh = profile.speedLimitKmh,
            sportAmp = profile.battMaxA.toInt()
        )
        if (!ble.writeMotor(updated, modes)) showToast("Read controller settings before applying a profile")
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

    fun backupConfigsToLocal() = viewModelScope.launch {
        val files = mapOf("mcconf_backup.bin" to ble.mcConf.value?.rawPayload,
            "appconf_backup.bin" to ble.appConf.value?.rawPayload).filterValues { it != null }
        if (files.isEmpty()) return@launch showToast("Read configs from scooter first")
        val result = withContext(Dispatchers.IO) {
            try {
                val dir = File(getApplication<Application>().getExternalFilesDir(null), "backups").apply { mkdirs() }
                files.forEach { (name, bytes) -> dir.resolve(name).writeBytes(requireNotNull(bytes)) }
                "Backed up ${files.size} configs to ${dir.name}/"
            } catch (_: java.io.IOException) {
                "Could not save configuration backups"
            }
        }
        showToast(result)
    }

    override fun onCleared() {
        session.hasActivity = false
        session.releaseIfUnused()
        super.onCleared()
    }
}
