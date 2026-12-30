package com.openmi.ride

import android.app.Application
import org.maplibre.android.MapLibre

class OpenMiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
    }
}
