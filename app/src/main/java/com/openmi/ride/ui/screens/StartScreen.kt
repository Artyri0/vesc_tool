package com.openmi.ride.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.MainViewModel
import com.openmi.ride.R
import com.openmi.ride.ble.BleConnectionState
import com.openmi.ride.data.ThemeMode
import com.openmi.ride.ui.theme.AccentPreset

@Composable
internal fun StartScreen(
    vm: MainViewModel,
    clearance: Dp,
    onRt: () -> Unit,
    onMap: () -> Unit,
    onConfig: (ConfigSection) -> Unit
) {
    val ble = vm.ble
    val state by ble.connectionState.collectAsStateWithLifecycle()
    val name by ble.connectedName.collectAsStateWithLifecycle()
    val devices by ble.scannedDevices.collectAsStateWithLifecycle()
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val status by ble.statusBanner.collectAsStateWithLifecycle()
    val recording by vm.tracker.recording.collectAsStateWithLifecycle()
    val automatic by vm.autoConnected.collectAsStateWithLifecycle()
    val waiting = state == BleConnectionState.WAITING
    val connected = state == BleConnectionState.CONNECTED
    val scanning = state == BleConnectionState.SCANNING
    val context = LocalContext.current
    var bluetoothOn by remember { mutableStateOf(ble.bluetoothEnabled()) }
    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        bluetoothOn = ble.bluetoothEnabled()
    }
    var showPermission by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    if (showAppearance) AppearanceDialog(vm) { showAppearance = false }
    var logs by rememberSaveable { mutableStateOf(false) }
    var hideDevices by rememberSaveable { mutableStateOf(false) }
    var searched by rememberSaveable { mutableStateOf(false) }
    if (logs) RideOptions(vm, { logs = false }, onMap)
    fun withBluetooth(action: () -> Unit) {
        val required = if (Build.VERSION.SDK_INT >= 31) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        showPermission = required.any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (!showPermission) action()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        bluetoothOn = ble.bluetoothEnabled()
        if (bluetoothOn) showPermission = false
    }
    LaunchedEffect(bluetoothOn, state, hideDevices, prefs.autoConnect) {
        if (bluetoothOn && state == BleConnectionState.DISCONNECTED && !searched && !hideDevices && !prefs.autoConnect) {
            withBluetooth {
                searched = true
                ble.startScan()
            }
        }
    }
    DisposableEffect(ble, context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                bluetoothOn = ble.bluetoothEnabled()
                if (!bluetoothOn) {
                    searched = false
                    ble.stopScan()
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        onDispose {
            context.unregisterReceiver(receiver)
            if (ble.connectionState.value == BleConnectionState.SCANNING) ble.stopScan()
        }
    }
    val preferred = prefs.preferredMac
    var alias by remember { mutableStateOf<String?>(null) }
    alias?.let { current ->
        AlertDialog(
            onDismissRequest = { alias = null },
            title = { Text(stringResource(R.string.set_name)) },
            text = {
                OutlinedTextField(value = current, onValueChange = { alias = it.take(40) }, singleLine = true,
                    label = { Text(preferred) })
            },
            confirmButton = {
                TextButton(onClick = { vm.setPreferredDevice(preferred, current.trim()); alias = null },
                    enabled = current.isNotBlank()) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { alias = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    val nearby = remember(devices, preferred) { devices.filterNot { it.address == preferred } }
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = clearance), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 648.dp && maxWidth > maxHeight
        val narrow = (if (wide) maxWidth / 2 else maxWidth) < 360.dp || LocalDensity.current.fontScale > 1.2f
        val connection: LazyListScope.() -> Unit = {
            item("brand", "brand") {
                Image(
                    painterResource(R.drawable.neutral_vesc_tool), stringResource(R.string.app_name),
                    modifier = Modifier.fillMaxWidth().heightIn(max = if (wide) 100.dp else 144.dp)
                        .background(Color(0xff1e2126), RoundedCornerShape(24.dp))
                        .padding(vertical = 12.dp)
                )
            }
            item("connection", "status") {
                Surface(color = cs.surfaceContainer, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (connected) Icons.Rounded.BluetoothConnected else Icons.Rounded.Bluetooth,
                            null, tint = cs.primary)
                        Column(Modifier.weight(1f)) {
                            Text(name.ifBlank { stringResource(if (narrow) R.string.ble else R.string.bluetooth) },
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(when {
                                !bluetoothOn -> stringResource(R.string.bluetooth_off)
                                scanning -> stringResource(R.string.scanning)
                                waiting -> stringResource(R.string.waiting_device)
                                else -> status
                            },
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                        if (!bluetoothOn) {
                            FilledTonalButton(onClick = {
                                withBluetooth {
                                    runCatching { enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                                        .onFailure { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                                }
                            }) { Text(stringResource(R.string.enable_bluetooth)) }
                        } else if (state == BleConnectionState.DISCONNECTED) {
                            Button(onClick = { withBluetooth { searched = true; hideDevices = false; ble.startScan() } },
                                modifier = Modifier.heightIn(min = 48.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.BluetoothSearching, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.scan))
                            }
                        } else {
                            FilledTonalButton(onClick = { if (scanning) ble.stopScan() else vm.disconnect() }) {
                                if (scanning || state == BleConnectionState.CONNECTING) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(if (scanning) R.string.stop else if (connected)
                                    R.string.disconnect else R.string.cancel))
                            }
                        }
                    }
                }
            }
            if (showPermission) {
                item("permission", "permission") {
                    Text(stringResource(R.string.ble_permission), color = cs.error)
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)))
                        showPermission = false
                    }) { Text(stringResource(R.string.app_settings)) }
                }
            }
            if (!connected && state != BleConnectionState.CONNECTING) {
                item("nearby", "heading") {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.nearby), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        TextButton(onClick = {
                            hideDevices = !hideDevices
                            if (hideDevices && scanning) ble.stopScan()
                            else if (!hideDevices && bluetoothOn && !automatic) withBluetooth { searched = true; ble.startScan() }
                        }) { Text(stringResource(if (hideDevices) R.string.show_devices else R.string.hide_devices)) }
                    }
                }
            }
            if (preferred.isNotBlank() && (!hideDevices || connected)) {
                item("preferred", "device") {
                    DeviceRow(prefs.preferredName, preferred, true,
                        onConnect = { withBluetooth { ble.connect(preferred, prefs.preferredName) } },
                        onStar = { vm.setPreferredDevice("", "") },
                        onRename = { alias = prefs.preferredName }, showConnect = bluetoothOn && !connected && !waiting)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(stringResource(R.string.auto_connect), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.auto_description), style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant)
                        }
                        Switch(checked = automatic, onCheckedChange = { enabled ->
                            if (!enabled) vm.setAutoConnect(false)
                            else withBluetooth { vm.setAutoConnect(true) }
                        }, modifier = Modifier.semantics { contentDescription = context.getString(R.string.auto_connect) })
                    }
                }
            }
            if (bluetoothOn && !hideDevices && !automatic && (scanning || state == BleConnectionState.DISCONNECTED)) {
                if (preferred.isBlank()) {
                    item("autoHint") {
                        Text(stringResource(R.string.auto_hint), style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
                    }
                }
                if (searched && preferred.isBlank() && nearby.isEmpty()) {
                    item("empty", "empty") {
                        Text(if (scanning) "" else stringResource(R.string.no_devices), style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                    }
                }
                items(nearby, key = { it.address }, contentType = { "device" }) { d ->
                    DeviceRow(d.name, d.address, false,
                        onConnect = { withBluetooth { ble.connect(d.address, d.name) } },
                        onStar = { vm.setPreferredDevice(d.address, d.name) }, rssi = d.rssi)
                }
            }
        }
        val shortcuts: LazyListScope.() -> Unit = {
            item("tools", "heading") {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.tools), Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium, color = cs.onSurfaceVariant)
                    TextButton(onClick = { logs = true }) {
                        Icon(Icons.Rounded.Route, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ride_options))
                    }
                    IconButton(onClick = { showAppearance = true }) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.appearance), tint = cs.onSurfaceVariant)
                    }
                }
            }
            item("config", "shortcuts") {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tool(R.string.motor_cfg, Icons.Rounded.ElectricBolt) { onConfig(ConfigSection.MOTOR) }
                    Tool(R.string.app_cfg, Icons.Rounded.Tune) { onConfig(ConfigSection.APP) }
                    Tool(R.string.openmi, Icons.Rounded.ElectricScooter) { onConfig(ConfigSection.OPENMI) }
                }
            }
            item("monitor", "shortcuts") {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tool(R.string.rt_data, Icons.Rounded.Speed, active = connected) { onRt() }
                    Tool(R.string.profiles, Icons.Rounded.AccountCircle) { onConfig(ConfigSection.PROFILES) }
                    Tool(R.string.firmware, Icons.Rounded.SystemUpdate) { onConfig(ConfigSection.SYSTEM) }
                }
            }
            item("actions", "shortcuts") {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tool(R.string.backup, Icons.Rounded.Save, enabled = connected) { vm.backupConfigsToLocal() }
                    Tool(if (recording) R.string.stop_log else R.string.start_log,
                        if (recording) Icons.Rounded.Stop else Icons.Rounded.FiberManualRecord,
                        active = recording) { vm.record() }
                    Tool(R.string.sync, Icons.Rounded.Sync, enabled = connected) {
                        ble.requestMcConf()
                        ble.requestAppConf()
                        ble.sendTerminalCmd("mode")
                        vm.showToast(context.getString(R.string.syncing))
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.widthIn(max = 1120.dp).fillMaxSize().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(connection, shortcuts).forEach { items ->
                    LazyColumn(
                        Modifier.weight(1f), contentPadding = PaddingValues(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp), content = items
                    )
                }
            }
        } else {
            LazyColumn(
                Modifier.widthIn(max = 640.dp).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                connection()
                shortcuts()
            }
        }
    }
}

@Composable
private fun DeviceRow(
    name: String, address: String, preferred: Boolean, onConnect: () -> Unit, onStar: () -> Unit,
    rssi: Int? = null, onRename: (() -> Unit)? = null, showConnect: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = if (preferred) cs.secondaryContainer else cs.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bluetooth, null, tint = cs.primary)
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(name, style = MaterialTheme.typography.titleSmall, overflow = TextOverflow.Ellipsis, maxLines = 1)
                    Text(address, style = MaterialTheme.typography.bodySmall)
                }
                if (rssi != null) Text("$rssi dBm", style = MaterialTheme.typography.labelSmall)
                IconButton(onClick = onStar) {
                    Icon(if (preferred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        stringResource(if (preferred) R.string.unprefer else R.string.prefer), tint = cs.primary)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (preferred) Text(stringResource(R.string.preferred), style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.weight(1f))
                if (onRename != null) TextButton(onClick = onRename) { Text(stringResource(R.string.set_name)) }
                if (showConnect) FilledTonalButton(onClick = onConnect,
                    modifier = Modifier.semantics { onClick("Connect to $name", null) }) {
                    Text(stringResource(R.string.connect_device))
                }
            }
        }
    }
}

@Composable
private fun RowScope.Tool(
    @StringRes label: Int, icon: ImageVector, active: Boolean = false, enabled: Boolean = true,
    action: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
    Surface(
        onClick = action, enabled = enabled, modifier = Modifier.weight(1f).fillMaxHeight(),
        shape = RoundedCornerShape(16.dp),
        color = if (active) cs.primaryContainer else cs.surfaceContainer,
        contentColor = when {
            !enabled -> cs.onSurface.copy(alpha = .38f)
            active -> cs.onPrimaryContainer
            else -> cs.onSurface
        }
    ) {
        Column(
            Modifier.heightIn(min = if (compact) 72.dp else 88.dp).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterVertically)
        ) {
            Icon(icon, null, tint = if (enabled && !active) cs.primary else LocalContentColor.current)
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AppearanceDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val prefs by vm.userPrefs.collectAsStateWithLifecycle()
    val supportsWallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.appearance)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(selected = prefs.themeMode == mode, onClick = { vm.setThemeMode(mode) },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                            modifier = Modifier.weight(1f))
                    }
                }
                if (supportsWallpaper) {
                    Row(Modifier.fillMaxWidth().toggleable(value = prefs.dynamicColor, role = Role.Switch,
                        onValueChange = { vm.setDynamicColor(it) }), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.wallpaper_colors), Modifier.weight(1f))
                        Switch(checked = prefs.dynamicColor, onCheckedChange = null)
                    }
                }
                if (!supportsWallpaper || !prefs.dynamicColor) {
                    Text(stringResource(R.string.accent), style = MaterialTheme.typography.titleSmall)
                    Column(Modifier.selectableGroup()) {
                        AccentPreset.entries.forEach { preset ->
                            val selected = prefs.accentPreset == preset
                            ListItem(
                                headlineContent = { Text(preset.label) },
                                leadingContent = { Icon(Icons.Rounded.Circle, null, tint = preset.lightPrimary) },
                                trailingContent = { RadioButton(selected, onClick = null) },
                                modifier = Modifier.selectable(selected, role = Role.RadioButton) {
                                    vm.setAccentPreset(preset)
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
