package com.openmi.ride.ui.screens

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.R
import com.openmi.ride.location.RideLog
import com.openmi.ride.service.RecordTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun requestTile(context: Context, result: (Int) -> Unit) {
    if (Build.VERSION.SDK_INT < 33) {
        result(R.string.tile_instructions)
        return
    }
    val bar = context.getSystemService(StatusBarManager::class.java)
    bar.requestAddTileService(
        ComponentName(context, RecordTileService::class.java), context.getString(R.string.ride_tile),
        Icon.createWithResource(context, R.drawable.ic_ride), context.mainExecutor
    ) { response ->
        val added = response == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
            response == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
        result(if (added) R.string.tile_added else R.string.tile_instructions)
    }
}

private fun Context.packageUri() = Uri.fromParts("package", packageName, null)

private fun requestBatteryAccess(context: Context) {
    val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, context.packageUri())
    try {
        context.startActivity(request)
    } catch (_: android.content.ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, context.packageUri()))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RideOptions(vm: MainViewModel, onDismiss: () -> Unit, onMap: () -> Unit) {
    val context = LocalContext.current
    val manager = context.getSystemService(PowerManager::class.java)
    val scope = rememberCoroutineScope()
    val tracker = vm.tracker
    val active by tracker.recording.collectAsStateWithLifecycle()
    val saved by tracker.lastSaved.collectAsStateWithLifecycle()
    val settings = NotificationManagerCompat.from(context)
    var notifications by remember { mutableStateOf(settings.areNotificationsEnabled()) }
    var unrestricted by remember { mutableStateOf(manager.isIgnoringBatteryOptimizations(context.packageName)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        notifications = settings.areNotificationsEnabled()
        unrestricted = manager.isIgnoringBatteryOptimizations(context.packageName)
    }
    val requestNotification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications = it
    }
    val files by produceState(initialValue = emptyList<java.io.File>(), saved, active) {
        value = withContext(Dispatchers.IO) { RideLog.sessions(tracker.logRoot) }
    }
    var exportName by rememberSaveable { mutableStateOf("") }
    val archive = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.exportLog(exportName, uri)
    }
    var tileStatus by remember { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text(stringResource(R.string.ride_options), style = MaterialTheme.typography.headlineSmall)
                Text(stringResource(R.string.ride_options_help), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 8.dp))
                Button({ vm.record() }, Modifier.fillMaxWidth()) {
                    Icon(if (active) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (active) R.string.stop_log else R.string.tile_start))
                }
            }
            item {
                FilledTonalButton(onClick = { requestTile(context) { tileStatus = it } }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.AddBox, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.add_tile))
                }
                if (tileStatus != 0) Text(stringResource(tileStatus), style = MaterialTheme.typography.bodySmall)
                if (!notifications) {
                    OutlinedButton(onClick = {
                        if (Build.VERSION.SDK_INT >= 33) requestNotification.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.allow_notifications)) }
                }
                if (unrestricted) {
                    Text(stringResource(R.string.battery_unrestricted), style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedButton(onClick = { requestBatteryAccess(context) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.BatterySaver, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.battery_access))
                    }
                    Text(stringResource(R.string.battery_description), style = MaterialTheme.typography.bodySmall)
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.saved_rides), style = MaterialTheme.typography.titleMedium)
                if (files.isEmpty()) Text(stringResource(R.string.no_rides), style = MaterialTheme.typography.bodyMedium)
            }
            items(files, key = { it.name }) { folder ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(folder.name.removePrefix("ride_").replace('_', ' '), Modifier.weight(1f))
                    IconButton(enabled = !active, onClick = {
                        scope.launch {
                            if (vm.loadRoute(folder)) {
                                onDismiss()
                                onMap()
                            } else {
                                onDismiss()
                                vm.showToast(context.getString(R.string.no_route))
                            }
                        }
                    }) { Icon(Icons.Rounded.Map, stringResource(R.string.open_route)) }
                    IconButton(enabled = !active, onClick = {
                        exportName = folder.name
                        archive.launch("${folder.name}.zip")
                    }) { Icon(Icons.Rounded.Download, stringResource(R.string.save_archive)) }
                }
            }
        }
    }
}
