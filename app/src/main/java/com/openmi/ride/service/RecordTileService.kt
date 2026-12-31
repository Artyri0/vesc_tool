package com.openmi.ride.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.openmi.ride.OpenMiApp
import com.openmi.ride.R
import kotlinx.coroutines.*

class RecordTileService : TileService() {
    private val tracker get() = (application as OpenMiApp).session.tracker
    private var watch: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        watch?.cancel()
        watch = CoroutineScope(Dispatchers.Main.immediate).launch {
            tracker.recording.collect { active ->
                val tile = qsTile ?: return@collect
                tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = getString(R.string.ride_tile)
                val action = getString(if (active) R.string.stop_log else R.string.tile_start)
                if (Build.VERSION.SDK_INT >= 29) tile.subtitle = action
                tile.contentDescription = "${tile.label}, $action"
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        watch?.cancel()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (tracker.recording.value) {
            RideService.stopRecording(this)
            return
        }
        if (isLocked) unlockAndRun { startRide() } else startRide()
    }

    @Suppress("DEPRECATION")
    private fun startRide() {
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(RecordEntryActivity.pending(this))
        else startActivityAndCollapse(RecordEntryActivity.intent(this))
    }

    companion object {
        fun refresh(context: Context) {
            requestListeningState(context, ComponentName(context, RecordTileService::class.java))
        }
    }
}
