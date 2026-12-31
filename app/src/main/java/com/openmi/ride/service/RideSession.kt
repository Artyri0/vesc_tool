package com.openmi.ride.service

import android.app.Application
import com.openmi.ride.ble.VescBleClient
import com.openmi.ride.data.UserPrefs
import com.openmi.ride.data.UserPrefsRepository
import com.openmi.ride.location.RideTracker
import com.openmi.ride.ui.screens.TripCounter
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** The activity, Quick Settings tile and foreground service share exactly one GATT and one ride. */
class RideSession(app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val ble = VescBleClient(app)
    val tracker = RideTracker(app)
    val prefsRepo = UserPrefsRepository(app)
    val preferences = prefsRepo.prefsFlow.stateIn(scope, SharingStarted.Eagerly, UserPrefs())
    val error = MutableStateFlow<String?>(null)
    val linkActive = MutableStateFlow(false)
    private val _tripKm = MutableStateFlow(0f)
    val tripKm = _tripKm.asStateFlow()
    var hasActivity = false

    init {
        scope.launch {
            val trip = TripCounter()
            ble.values.collect { values ->
                tracker.updateTelemetry(values)
                if (values.timestampMs > 0L) _tripKm.value = trip.record(values.distanceKm)
                else trip.skipGap()
            }
        }
    }

    fun releaseIfUnused() {
        if (!hasActivity && !tracker.recording.value && !linkActive.value) ble.disconnect()
    }
}
