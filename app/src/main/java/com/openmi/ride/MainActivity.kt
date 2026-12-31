package com.openmi.ride

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.ui.screens.*
import com.openmi.ride.service.RideService
import com.openmi.ride.ui.theme.OpenMiTheme
import com.openmi.ride.ui.theme.tactilePressScale

private enum class NavTab(@StringRes val label: Int, val icon: ImageVector) {
    START(R.string.start, Icons.Rounded.Home),
    RT(R.string.rt_data, Icons.Rounded.Speed),
    MAP(R.string.map_3d, Icons.Rounded.Map),
    BMS(R.string.bms, Icons.Rounded.BatteryChargingFull),
    CONFIG(R.string.config, Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            val permissions = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                permissions += Manifest.permission.BLUETOOTH_SCAN
                permissions += Manifest.permission.BLUETOOTH_CONNECT
            }
            if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
            permLauncher.launch(permissions.toTypedArray())
        }
        setContent {
            val prefs by vm.userPrefs.collectAsStateWithLifecycle()
            LaunchedEffect(prefs.autoConnect, prefs.preferredMac) {
                if (prefs.autoConnect && prefs.preferredMac.isNotBlank() &&
                    !vm.autoConnected.value && RideService.hasBluetooth(this@MainActivity)) {
                    vm.setAutoConnect(true)
                }
            }
            OpenMiTheme(prefs.themeMode, prefs.dynamicColor, prefs.accentPreset) {
                // uiMode changes do not recreate this activity. Follow the actual app surface
                // even when the user overrides the system theme in Appearance.
                val lightSurface = MaterialTheme.colorScheme.surface.luminance() > .5f
                LaunchedEffect(lightSurface) {
                    val bars = WindowCompat.getInsetsController(window, window.decorView)
                    bars.isAppearanceLightStatusBars = lightSurface
                    bars.isAppearanceLightNavigationBars = lightSurface
                }
                MainScreen(vm)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MainScreen(vm: MainViewModel) {
    val message by vm.toastMessage.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    var selected by rememberSaveable { mutableStateOf(NavTab.START) }
    var config by rememberSaveable { mutableStateOf(ConfigSection.MOTOR) }
    val openConfig: (ConfigSection) -> Unit = {
        config = it
        selected = NavTab.CONFIG
    }
    LaunchedEffect(message) {
        val msg = message ?: return@LaunchedEffect
        host.showSnackbar(msg, duration = SnackbarDuration.Short)
        vm.clearToast()
    }
    BackHandler(selected != NavTab.START) { selected = NavTab.START }

    val motion = MaterialTheme.motionScheme
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        val rail = maxWidth >= 600.dp || (maxWidth > maxHeight && maxWidth >= 480.dp)
        Row {
            if (rail) TabToolbar(selected, vertical = true) { selected = it }
            Scaffold(
                snackbarHost = { SnackbarHost(host) },
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical),
                bottomBar = {
                    if (!rail) TabToolbar(selected) { selected = it }
                }
            ) { padding ->
                AnimatedContent(
                    targetState = selected,
                    modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()),
                    transitionSpec = {
                        val fade = fadeIn(motion.defaultEffectsSpec())
                        val enter = if (targetState == NavTab.MAP || initialState == NavTab.MAP) fade
                        else fade + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.96f)
                        enter togetherWith fadeOut(motion.fastEffectsSpec())
                    },
                    label = "destination"
                ) { tab ->
                    val clearance = padding.calculateBottomPadding()
                    when (tab) {
                        NavTab.START -> StartScreen(vm, clearance, { selected = NavTab.RT }, { selected = NavTab.MAP }, openConfig)
                        NavTab.RT -> DashboardScreen(vm, clearance, { selected = NavTab.START },
                            { openConfig(ConfigSection.OPENMI) })
                        NavTab.MAP -> Map3DScreen(vm, clearance)
                        NavTab.BMS -> BmsScreen(vm, clearance)
                        NavTab.CONFIG -> ConfigScreen(vm, clearance, config, openConfig)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TabToolbar(selected: NavTab, vertical: Boolean = false, onSelect: (NavTab) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val indicator = animateFloatAsState(
        selected.ordinal.toFloat(), motion.defaultSpatialSpec(), label = "tabPosition"
    )
    val edge = if (vertical) {
        Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
            .padding(horizontal = 6.dp)
    } else {
        Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp)
    }
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(
        toolbarContainerColor = cs.surfaceContainerHigh, toolbarContentColor = cs.onSurface
    )
    BoxWithConstraints(edge, contentAlignment = Alignment.Center) {
        val span = if (vertical) maxHeight else maxWidth
        val slot = ((span - 40.dp) / NavTab.entries.size).coerceIn(48.dp, 58.dp)
        // A single moving highlight, independent of the layout and each tab's hit area.
        val track = Modifier.selectableGroup().drawBehind {
            val cell = (if (vertical) size.height else size.width) / NavTab.entries.size
            val position = indicator.value
            val stretch = abs(position - selected.ordinal).coerceAtMost(1f)
            val length = cell * (.91f + .15f * stretch)
            val breadth = (if (vertical) size.width else size.height) * (.96f - .14f * stretch)
            val location = (position + .5f) * cell
            val center = if (vertical) Offset(size.width / 2, location) else {
                Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - location else location, size.height / 2)
            }
            val pill = if (vertical) Size(breadth, length) else Size(length, breadth)
            drawRoundRect(cs.primaryContainer, center - Offset(pill.width * .5f, pill.height * .5f),
                pill, CornerRadius(breadth * .5f))
        }
        val icons: @Composable () -> Unit = {
            NavTab.entries.forEach { tab ->
                val active = tab == selected
                val interaction = remember { MutableInteractionSource() }
                val tint = animateColorAsState(
                    if (active) cs.onPrimaryContainer else cs.onSurfaceVariant,
                    motion.fastEffectsSpec(), label = "tabTint"
                )
                val scale = animateFloatAsState(
                    if (active) 1.13f else 1f, motion.fastSpatialSpec(), label = "tabIcon"
                )
                Box(
                    modifier = (if (vertical) Modifier.size(48.dp, slot) else Modifier.size(slot, 48.dp))
                        .clip(CircleShape).tactilePressScale(interaction, .9f)
                        .selectable(active, interaction, null, role = Role.Tab) { onSelect(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(tab.icon, contentDescription = stringResource(tab.label), tint = tint.value,
                        modifier = Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value })
                }
            }
        }
        if (vertical) {
            VerticalFloatingToolbar(expanded = true, colors = colors) { Column(track) { icons() } }
        } else {
            HorizontalFloatingToolbar(expanded = true, colors = colors) { Row(track) { icons() } }
        }
    }
}
