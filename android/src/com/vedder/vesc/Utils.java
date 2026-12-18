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
import android.location.LocationManager;
import java.util.ArrayList;
import java.util.List;

public class Utils
{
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
