package com.openmi.ride

import android.app.Application
import com.openmi.ride.service.RideSession
import org.maplibre.android.MapLibre

class OpenMiApp : Application() {
    val session by lazy { RideSession(this) }

    override fun onCreate() {
        super.onCreate()
        MapLibre.getInstance(this)
    }
}
