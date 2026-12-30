package com.openmi.ride

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.openmi.ride.ui.screens.BmsScreen
import com.openmi.ride.ui.screens.ConfigScreen
import com.openmi.ride.ui.screens.DashboardScreen
import com.openmi.ride.ui.screens.Map3DScreen
import com.openmi.ride.ui.theme.OpenMiTheme

private enum class NavTab(val label: String, val icon: ImageVector) {
    RIDE("Ride", Icons.Rounded.Speed),
    MAP("Map 3D", Icons.Rounded.Map),
    BMS("BMS", Icons.Rounded.BatteryChargingFull),
    CONFIG("Config", Icons.Rounded.Tune)
}

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestRuntimePermissions()

        setContent {
            val dark by vm.darkTheme.collectAsStateWithLifecycle()
            val preset by vm.accentPreset.collectAsStateWithLifecycle()
            var selectedTab by remember { mutableStateOf(NavTab.RIDE) }

            OpenMiTheme(darkTheme = dark, preset = preset) {
                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        when (selectedTab) {
                            NavTab.RIDE -> DashboardScreen(vm)
                            NavTab.MAP -> Map3DScreen(vm)
                            NavTab.BMS -> BmsScreen(vm)
                            NavTab.CONFIG -> ConfigScreen(vm)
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
