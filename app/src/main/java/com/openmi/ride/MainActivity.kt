package com.openmi.ride

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.ui.screens.BmsScreen
import com.openmi.ride.ui.screens.ConfigScreen
import com.openmi.ride.ui.screens.DashboardScreen
import com.openmi.ride.ui.screens.Map3DScreen
import com.openmi.ride.ui.theme.OpenMiTheme
import com.openmi.ride.ui.theme.rememberMorphingShape
import com.openmi.ride.ui.theme.tactilePressScale

private enum class NavTab(
    val label: String,
    val iconInactive: ImageVector,
    val iconActive: ImageVector
) {
    RIDE("Ride", Icons.Outlined.Speed, Icons.Rounded.Speed),
    MAP("Map 3D", Icons.Outlined.Map, Icons.Rounded.Map),
    BMS("BMS", Icons.Outlined.BatteryChargingFull, Icons.Rounded.BatteryChargingFull),
    CONFIG("Config", Icons.Outlined.Tune, Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissions()

        setContent {
            val prefs by vm.userPrefs.collectAsStateWithLifecycle()
            val toast by vm.toastMessage.collectAsStateWithLifecycle()
            var selectedTab by rememberSaveable { mutableStateOf(NavTab.RIDE) }
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(toast) {
                val msg = toast ?: return@LaunchedEffect
                snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                vm.clearToast()
            }

            OpenMiTheme(
                themeMode = prefs.themeMode,
                dynamicColor = prefs.dynamicColor,
                preset = prefs.accentPreset
            ) {
                val cs = MaterialTheme.colorScheme
                val motion = MaterialTheme.motionScheme

                Scaffold(
                    containerColor = cs.surface,
                    bottomBar = {
                        Box(Modifier.fillMaxWidth().windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )) {
                            // Real M3 Expressive Floating Toolbar navigation hub
                            HorizontalFloatingToolbar(
                                expanded = true,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(top = 10.dp, bottom = 14.dp, start = 8.dp, end = 8.dp),
                                colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(
                                    toolbarContainerColor = cs.surfaceContainerHighest,
                                    toolbarContentColor = cs.onSurface
                                )
                            ) {
                                NavTab.entries.forEach { tab ->
                                    val selected = selectedTab == tab
                                    val interaction = remember { MutableInteractionSource() }
                                    val itemShape = rememberMorphingShape(
                                        selected = selected,
                                        restRadius = 24.dp,
                                        activeRadius = 16.dp
                                    )
                                    val bg by animateColorAsState(
                                        if (selected) cs.primaryContainer else Color.Transparent,
                                        motion.defaultEffectsSpec(),
                                        label = "tabBg"
                                    )
                                    Row(
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(itemShape)
                                            .background(bg)
                                            .tactilePressScale(interaction, pressedScale = 0.93f)
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = null
                                            ) { selectedTab = tab }
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (selected) tab.iconActive else tab.iconInactive,
                                            contentDescription = tab.label,
                                            tint = if (selected) cs.onPrimaryContainer else cs.onSurfaceVariant
                                        )
                                        if (selected) {
                                            Text(
                                                text = tab.label,
                                                maxLines = 1,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = cs.onPrimaryContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState
                        )
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                            .padding(top = innerPadding.calculateTopPadding())
                    ) {
                        // Expressive spring spatial screen transition (pure fade for MapView to avoid GL transform artifacts)
                        AnimatedContent(
                            targetState = selectedTab,
                            transitionSpec = {
                                if (targetState == NavTab.MAP || initialState == NavTab.MAP) {
                                    fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                                } else {
                                    (fadeIn(motion.defaultEffectsSpec()) +
                                        scaleIn(initialScale = 0.96f, animationSpec = motion.defaultSpatialSpec()))
                                        .togetherWith(fadeOut(motion.fastEffectsSpec()))
                                }
                            },
                            label = "navTab"
                        ) { tab ->
                            val clearance = innerPadding.calculateBottomPadding()
                            when (tab) {
                                NavTab.RIDE -> DashboardScreen(vm, clearance)
                                NavTab.MAP -> Map3DScreen(vm, clearance)
                                NavTab.BMS -> BmsScreen(vm, clearance)
                                NavTab.CONFIG -> ConfigScreen(vm, clearance)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun requestRuntimePermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        permLauncher.launch(perms.toTypedArray())
    }
}
