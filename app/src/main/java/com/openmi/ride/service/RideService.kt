package com.openmi.ride.service

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.openmi.ride.MainActivity
import com.openmi.ride.OpenMiApp
import com.openmi.ride.R
import com.openmi.ride.ble.BleConnectionState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Auto-connect and recording are independent opt-ins. The location service type
 * is added only by an explicit record action while the user can see the app.
 */
class RideService : Service() {
    private val session get() = (application as OpenMiApp).session
    private val tracker get() = session.tracker
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val commands = Mutex()
    private var reconnect: Job? = null
    private var foreground = false
    private var lastStartId = 0
    private var preferred = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, getString(R.string.ride_channel), NotificationManager.IMPORTANCE_LOW
        ).apply { setSound(null, null); enableVibration(false) })
        scope.launch {
            combine(session.ble.connectionState, tracker.recording, tracker.gps.map { it.hasFix }.distinctUntilChanged()) {
                state, recording, hasFix -> Triple(state, recording, hasFix)
            }.collect {
                if (foreground) manager.notify(ID, notification(tracker.recording.value, session.linkActive.value))
                RecordTileService.refresh(this@RideService)
            }
        }
        scope.launch {
            tracker.recordingError.filter { it }.collect {
                if (tracker.recording.value) {
                    report(R.string.record_error)
                    commands.withLock { handle(STOP_RECORD, lastStartId) }
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        scope.launch {
            commands.withLock { handle(intent?.action, startId) }
        }
        // Only restore the explicitly enabled Bluetooth link. Never restart location by itself.
        return START_STICKY
    }

    private suspend fun handle(action: String?, id: Int) {
        val prefs = session.prefsRepo.prefsFlow.first()
        val oldLink = session.linkActive.value
        val priorRecording = tracker.recording.value
        val link = when (action) {
            START_LINK -> true
            STOP_LINK -> false
            else -> prefs.autoConnect
        } && prefs.preferredMac.isNotBlank() && hasBluetooth(this)
        val record = when (action) {
            START_RECORD -> canRecord(this)
            STOP_RECORD -> false
            else -> priorRecording
        }
        if (action == START_RECORD && !record) report(R.string.location_needed)
        if (action == START_LINK && !link) report(R.string.ble_permission)

        if (link || record) {
            val types = (if (link) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0) or
                (if (record) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0)
            try {
                ServiceCompat.startForeground(this, ID, notification(record, link), types)
                foreground = true
            } catch (e: RuntimeException) {
                report(R.string.service_unavailable)
                if (!oldLink && !priorRecording) stopSelfResult(id)
                return
            }
        }
        if (action == START_LINK || action == STOP_LINK) session.prefsRepo.setAutoConnect(link)
        session.linkActive.value = link
        if (link && (preferred != prefs.preferredMac || reconnect?.isActive != true)) {
            reconnect?.cancel()
            preferred = prefs.preferredMac
            session.ble.stopScan()
            reconnect = scope.launch {
                while (isActive) {
                    if (session.ble.connectionState.value == BleConnectionState.DISCONNECTED) {
                        if (!hasBluetooth(this@RideService)) {
                            stopLink(this@RideService)
                            break
                        }
                        // Direct LE connect works reliably on unbonded nRF51822 random addresses (unlike autoConnect=true)
                        session.ble.connect(preferred, prefs.preferredName.ifBlank { preferred }, auto = false)
                    }
                    session.ble.connectionState.first { it == BleConnectionState.DISCONNECTED }
                    delay(4000)
                }
            }
        } else if (!link) {
            reconnect?.cancel()
            reconnect = null
            preferred = ""
            if (session.ble.connectionState.value == BleConnectionState.WAITING ||
                session.ble.connectionState.value == BleConnectionState.CONNECTING) {
                session.ble.disconnect()
            }
        }
        if (record && !priorRecording) tracker.startRecording()
        if (!record && priorRecording) {
            tracker.stopRecording()?.join()
            if (!tracker.recordingError.value) {
                session.error.value = getString(R.string.ride_saved)
            }
        }
        RecordTileService.refresh(this)
        if (!link && !record && id == lastStartId) {
            foreground = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelfResult(id)
        }
    }

    private fun notification(record: Boolean, link: Boolean): Notification {
        val state = session.ble.connectionState.value
        val connected = state == BleConnectionState.CONNECTED
        val text = buildList {
            if (record) add(getString(if (tracker.gps.value.hasFix) R.string.gps_fixed else R.string.waiting_gps))
            if (connected) add(session.ble.connectedName.value.ifBlank { getString(R.string.connected) })
            else if (link) add(getString(R.string.waiting_device))
            else if (record) add(getString(R.string.gps_only))
        }.joinToString(" · ")
        val launch = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), FLAGS)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_ride)
            .setContentTitle(getString(if (record) R.string.ride_active else R.string.auto_connect))
            .setContentText(text)
            .setContentIntent(launch)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .apply {
                if (record) addAction(0, getString(R.string.stop_log), action(STOP_RECORD))
                else addAction(0, getString(R.string.start_log), RecordEntryActivity.pending(this@RideService))
                if (link) addAction(0, getString(R.string.stop_link), action(STOP_LINK))
            }.build()
    }

    private fun action(name: String) = PendingIntent.getService(this, 0,
        Intent(this, RideService::class.java).setAction(name), FLAGS)

    private fun report(text: Int) {
        session.error.value = getString(text)
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        foreground = false
        scope.cancel()
        session.linkActive.value = false
        tracker.stopRecording()
        session.releaseIfUnused()
        RecordTileService.refresh(this)
        super.onDestroy()
    }

    companion object {
        private const val ID = 771
        private const val CHANNEL = "ride_link"
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        private const val START_RECORD = "ride.start"
        private const val STOP_RECORD = "ride.stop"
        private const val START_LINK = "link.start"
        private const val STOP_LINK = "link.stop"

        fun hasBluetooth(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
            granted(context, Manifest.permission.BLUETOOTH_CONNECT)

        fun granted(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        fun canRecord(context: Context): Boolean =
            (granted(context, Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(context, Manifest.permission.ACCESS_COARSE_LOCATION)) &&
                LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

        fun toggleRecording(context: Context) {
            val session = (context.applicationContext as OpenMiApp).session
            if (session.tracker.recording.value) stopRecording(context)
            else if (canRecord(context)) startRecording(context)
            else context.startActivity(RecordEntryActivity.intent(context))
        }

        fun startLink(context: Context) = send(context, START_LINK)
        fun stopLink(context: Context) = send(context, STOP_LINK)
        fun startRecording(context: Context) = send(context, START_RECORD)
        fun stopRecording(context: Context) = send(context, STOP_RECORD)

        private fun send(context: Context, action: String) {
            val command = Intent(context, RideService::class.java).setAction(action)
            try {
                if (action == STOP_RECORD || action == STOP_LINK) context.startService(command)
                else ContextCompat.startForegroundService(context, command)
            } catch (_: IllegalStateException) {
                Toast.makeText(context, R.string.service_unavailable, Toast.LENGTH_LONG).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, R.string.service_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }
}
