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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.R
import com.openmi.ride.location.RideLog
import com.openmi.ride.location.RidePreview
import com.openmi.ride.service.RecordTileService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
internal fun RideOptions(
    vm: MainViewModel,
    onDismiss: () -> Unit,
    onMap: () -> Unit,
    onOpenCsv: (() -> Unit)? = null
) {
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
    val rides by produceState(initialValue = emptyList<RidePreview>(), saved, active) {
        value = withContext(Dispatchers.IO) { RideLog.discoverRides(tracker.logRoot) }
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
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ride_options), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Documents/OpenMi/logs/{telemetry, gps}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (onOpenCsv != null) {
                        FilledTonalButton(
                            enabled = !active,
                            onClick = onOpenCsv,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("CSV")
                        }
                    }
                }
                if (rides.isEmpty()) {
                    Text(
                        stringResource(R.string.no_rides),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            items(rides, key = { it.id }) { ride ->
                RidePreviewCard(
                    ride = ride,
                    enabled = !active,
                    onOpenMap = {
                        scope.launch {
                            if (vm.loadPreviewRoute(ride)) {
                                onDismiss()
                                onMap()
                            } else {
                                onDismiss()
                                vm.showToast(context.getString(R.string.no_route))
                            }
                        }
                    },
                    onExport = {
                        exportName = ride.id
                        archive.launch("${ride.id}.zip")
                    }
                )
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.ride_options_help), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp))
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
        }
    }
}

@Composable
private fun RidePreviewCard(
    ride: RidePreview,
    enabled: Boolean,
    onOpenMap: () -> Unit,
    onExport: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = enabled, onClick = onOpenMap)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mini route map snapshot thumbnail drawn from the ride's GPS track
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(cs.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (ride.normalizedPoints.size >= 2) {
                    val gridCol = cs.outlineVariant.copy(alpha = 0.35f)
                    val pathCol = cs.primary
                    Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
                        val w = size.width
                        val h = size.height
                        for (i in 1..2) {
                            drawLine(gridCol, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), strokeWidth = 1f)
                            drawLine(gridCol, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), strokeWidth = 1f)
                        }
                        val path = Path()
                        ride.normalizedPoints.forEachIndexed { idx, (nx, ny) ->
                            val px = nx * w
                            val py = ny * h
                            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
                        }
                        drawPath(
                            path = path,
                            color = pathCol,
                            style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        val first = ride.normalizedPoints.first()
                        val last = ride.normalizedPoints.last()
                        drawCircle(Color(0xFF22C55E), radius = 4f, center = Offset(first.first * w, first.second * h))
                        drawCircle(Color(0xFFEF4444), radius = 4f, center = Offset(last.first * w, last.second * h))
                    }
                } else {
                    Icon(Icons.Rounded.Map, contentDescription = null, tint = cs.onSurfaceVariant)
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (ride.displayTime.isNotBlank()) "${ride.displayDate} · ${ride.displayTime}" else ride.displayDate,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )
                Text(
                    text = if (ride.pointCount > 1) {
                        String.format(Locale.US, "%.2f km · %d GPS pts", ride.distanceKm, ride.pointCount)
                    } else {
                        "Telemetry only"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = cs.primary
                )
            }

            if (ride.sourceFolder != null) {
                IconButton(enabled = enabled, onClick = onExport) {
                    Icon(Icons.Rounded.Download, stringResource(R.string.save_archive), tint = cs.onSurfaceVariant)
                }
            }
        }
    }
}
