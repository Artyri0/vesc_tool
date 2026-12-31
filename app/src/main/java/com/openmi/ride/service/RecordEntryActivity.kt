package com.openmi.ride.service

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.openmi.ride.OpenMiApp
import com.openmi.ride.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * User-initiated Quick Settings entry point. Android 14+ requires a visible activity
 * when promoting location work with foreground-only location permission.
 * Return to the previous app as soon as recording starts, without opening MainActivity.
 */
class RecordEntryActivity : ComponentActivity() {
    private var started = false
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!hasLocation()) {
            Toast.makeText(this, R.string.location_needed, Toast.LENGTH_LONG).show()
            finish()
        } else begin()
    }
    private val location = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (RideService.canRecord(this)) begin() else finish()
    }

    private fun hasLocation() = RideService.granted(this, Manifest.permission.ACCESS_FINE_LOCATION) ||
        RideService.granted(this, Manifest.permission.ACCESS_COARSE_LOCATION)

    override fun onResume() {
        super.onResume()
        if (!started) {
            started = true
            if (!hasLocation()) ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION))
            else begin()
        }
    }

    private fun begin() {
        if (!RideService.canRecord(this)) {
            location.launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            return
        }
        val tracker = (application as OpenMiApp).session.tracker
        lifecycleScope.launch {
            if (!tracker.recording.value) {
                RideService.startRecording(this@RecordEntryActivity)
                withTimeoutOrNull(4000) { tracker.recording.first { it } }
            }
            finish()
        }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, RecordEntryActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

        fun pending(context: Context): PendingIntent = PendingIntent.getActivity(context, 1, intent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
}
