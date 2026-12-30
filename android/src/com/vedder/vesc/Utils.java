/*
    Copyright 2019 Benjamin Vedder	benjamin@vedder.se

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    VESC Tool is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
    */

package com.vedder.vesc;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.os.Build;
import android.text.TextUtils;
import android.provider.Settings.SettingNotFoundException;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class Utils
{
    private static final Object sGpsLock = new Object();
    private static LocationManager sLocMgr = null;
    private static LocationListener sGpsListener = null;
    private static LocationListener sNetListener = null;
    private static boolean sGpsActive = false;

    private static long sSeq = 0;
    private static double sLat = 0.0;
    private static double sLon = 0.0;
    private static float sSpeedMs = 0.0f;
    private static boolean sHasSpeed = false;
    private static float sBearing = 0.0f;
    private static boolean sHasBearing = false;
    private static float sAccM = 999.0f;
    private static boolean sIsGps = false;
    private static long sFixTimeMs = 0;
    private static long sLastGpsFixMs = 0;

    private static void updateFix(Location loc, boolean fromGps) {
        if (loc == null) return;
        long now = System.currentTimeMillis();
        synchronized (sGpsLock) {
            if (!fromGps && sLastGpsFixMs > 0 && (now - sLastGpsFixMs) < 12000L) {
                return;
            }
            sLat = loc.getLatitude();
            sLon = loc.getLongitude();
            sHasSpeed = loc.hasSpeed();
            sSpeedMs = sHasSpeed ? loc.getSpeed() : 0.0f;
            sHasBearing = loc.hasBearing();
            sBearing = sHasBearing ? loc.getBearing() : 0.0f;
            sAccM = loc.hasAccuracy() ? loc.getAccuracy() : 50.0f;
            sIsGps = fromGps;
            sFixTimeMs = now;
            if (fromGps) {
                sLastGpsFixMs = now;
            }
            sSeq++;
        }
    }

    public static void startNativeGps(final Context ctx) {
        if (ctx == null) return;
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sGpsActive) return;
                    sLocMgr = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
                    if (sLocMgr == null) return;

                    sGpsListener = new LocationListener() {
                        @Override public void onLocationChanged(Location loc) { updateFix(loc, true); }
                        @Override public void onStatusChanged(String p, int s, Bundle e) {}
                        @Override public void onProviderEnabled(String p) {}
                        @Override public void onProviderDisabled(String p) {}
                    };
                    sNetListener = new LocationListener() {
                        @Override public void onLocationChanged(Location loc) { updateFix(loc, false); }
                        @Override public void onStatusChanged(String p, int s, Bundle e) {}
                        @Override public void onProviderEnabled(String p) {}
                        @Override public void onProviderDisabled(String p) {}
                    };

                    try {
                        Location lastGps = sLocMgr.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                        if (lastGps != null) {
                            updateFix(lastGps, true);
                        } else {
                            Location lastNet = sLocMgr.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                            if (lastNet != null) updateFix(lastNet, false);
                        }
                    } catch (SecurityException se) {
                        // Ignore if permission not yet granted
                    }

                    try {
                        if (sLocMgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                            sLocMgr.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500L, 0.0f, sGpsListener, Looper.getMainLooper());
                        }
                    } catch (Exception e) { e.printStackTrace(); }

                    try {
                        if (sLocMgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                            sLocMgr.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 5.0f, sNetListener, Looper.getMainLooper());
                        }
                    } catch (Exception e) { e.printStackTrace(); }

                    sGpsActive = true;
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    public static void stopNativeGps(final Context ctx) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                try {
                    if (sLocMgr != null) {
                        if (sGpsListener != null) sLocMgr.removeUpdates(sGpsListener);
                        if (sNetListener != null) sLocMgr.removeUpdates(sNetListener);
                    }
                    sGpsActive = false;
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }
        });
    }

    public static String getNativeGpsData() {
        synchronized (sGpsLock) {
            if (sSeq == 0) return "";
            long ageMs = Math.max(0L, System.currentTimeMillis() - sFixTimeMs);
            return String.format(Locale.US, "%d;%.7f;%.7f;%.3f;%d;%.2f;%d;%.1f;%d;%d",
                    sSeq, sLat, sLon, sSpeedMs, sHasSpeed ? 1 : 0,
                    sBearing, sHasBearing ? 1 : 0, sAccM, sIsGps ? 1 : 0, ageMs);
        }
    }
    public static void startVForegroundService(Context ctx) {
        try {
            Intent intent = new Intent(ctx, VForegroundService.class);
            intent.setAction(VForegroundService.ACTION_START_FOREGROUND_SERVICE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void stopVForegroundService(Context ctx) {
        try {
            Intent intent = new Intent(ctx, VForegroundService.class);
            intent.setAction(VForegroundService.ACTION_STOP_FOREGROUND_SERVICE);
            ctx.startService(intent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static boolean checkLocationEnabled(Context ctx) {
        int locationMode = 0;
        String locationProviders;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            return lm.isLocationEnabled();
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT){
            try {
                locationMode = Settings.Secure.getInt(ctx.getContentResolver(), Settings.Secure.LOCATION_MODE);
            } catch (SettingNotFoundException e) {
                e.printStackTrace();
                return false;
            }

            return locationMode != Settings.Secure.LOCATION_MODE_OFF;
        } else {
            locationProviders = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.LOCATION_PROVIDERS_ALLOWED);
            return !TextUtils.isEmpty(locationProviders);
        }
    }

    public static boolean hasBlePermissions(Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return activity.checkSelfPermission("android.permission.BLUETOOTH_SCAN") == PackageManager.PERMISSION_GRANTED &&
               activity.checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestPermissions(Activity activity) {
        if (activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return;
        }
        try {
            List<String> needed = new ArrayList<String>();
            if (Build.VERSION.SDK_INT >= 31) {
                needed.add("android.permission.BLUETOOTH_SCAN");
                needed.add("android.permission.BLUETOOTH_CONNECT");
            }
            needed.add("android.permission.ACCESS_FINE_LOCATION");
            if (Build.VERSION.SDK_INT < 33) {
                needed.add("android.permission.READ_EXTERNAL_STORAGE");
                needed.add("android.permission.WRITE_EXTERNAL_STORAGE");
            }
            List<String> missing = new ArrayList<String>();
            for (String perm : needed) {
                if (activity.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
                    missing.add(perm);
                }
            }
            if (!missing.isEmpty()) {
                activity.requestPermissions(missing.toArray(new String[0]), 1001);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
