package com.openmi.ride.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.openmi.ride.ui.theme.AccentPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "openmi_prefs")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

@Immutable
data class RideProfile(
    val id: String,
    val name: String,
    val motorMaxA: Float,
    val battMaxA: Float,
    val fwMaxA: Float,
    val fwDutyPct: Int,
    val speedLimitKmh: Int
)

@Immutable
data class UserPrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val accentPreset: AccentPreset = AccentPreset.COBALT,
    val signedSpeed: Boolean = true,
    val preferGps: Boolean = false,
    val autoConnect: Boolean = false,
    val preferredMac: String = "",
    val preferredName: String = "",
    val profiles: List<RideProfile> = defaultProfiles()
) {
    companion object {
        fun defaultProfiles() = listOf(
            RideProfile("eco", "Eco Range", 34f, 16f, 0f, 95, 18),
            RideProfile("city", "City Balanced", 48f, 28f, 9f, 89, 28),
            RideProfile("sport", "Sport Max", 50f, 28f, 12f, 88, 1337)
        )
    }
}

class UserPrefsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val SIGNED_SPEED = booleanPreferencesKey("signed_speed")
        val PREFER_GPS = booleanPreferencesKey("prefer_gps")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val PREFERRED_MAC = stringPreferencesKey("preferred_mac")
        val PREFERRED_NAME = stringPreferencesKey("preferred_name")
        val PROFILES_RAW = stringPreferencesKey("profiles_raw")
    }

    val prefsFlow: Flow<UserPrefs> = context.dataStore.data.map { p ->
        val mode = p[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM
        val dynamic = p[Keys.DYNAMIC_COLOR] ?: true
        val preset = p[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() } ?: AccentPreset.COBALT
        val rawProfiles = p[Keys.PROFILES_RAW]
        val profiles = if (rawProfiles.isNullOrBlank()) UserPrefs.defaultProfiles() else decodeProfiles(rawProfiles)
        UserPrefs(
            themeMode = mode,
            dynamicColor = dynamic,
            accentPreset = preset,
            signedSpeed = p[Keys.SIGNED_SPEED] ?: true,
            preferGps = p[Keys.PREFER_GPS] ?: false,
            autoConnect = p[Keys.AUTO_CONNECT] ?: false,
            preferredMac = p[Keys.PREFERRED_MAC] ?: "",
            preferredName = p[Keys.PREFERRED_NAME] ?: "",
            profiles = profiles
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.dataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setSpeedDisplay(signed: Boolean, gps: Boolean) {
        context.dataStore.edit {
            it[Keys.SIGNED_SPEED] = signed
            it[Keys.PREFER_GPS] = gps
        }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        context.dataStore.edit {
            it[Keys.AUTO_CONNECT] = enabled && !it[Keys.PREFERRED_MAC].isNullOrBlank()
        }
    }

    suspend fun setPreferredDevice(mac: String, name: String) {
        context.dataStore.edit {
            if (mac != it[Keys.PREFERRED_MAC]) it[Keys.AUTO_CONNECT] = false
            it[Keys.PREFERRED_MAC] = mac
            it[Keys.PREFERRED_NAME] = name
        }
    }

    suspend fun saveProfiles(list: List<RideProfile>) {
        context.dataStore.edit { it[Keys.PROFILES_RAW] = encodeProfiles(list) }
    }

    private fun encodeProfiles(list: List<RideProfile>): String =
        list.joinToString("\n") { p ->
            "${p.id}|${p.name.replace("|", " ")}|${p.motorMaxA}|${p.battMaxA}|${p.fwMaxA}|${p.fwDutyPct}|${p.speedLimitKmh}"
        }

    private fun decodeProfiles(raw: String): List<RideProfile> =
        raw.lineSequence().mapNotNull { line ->
            val c = line.split('|')
            if (c.size < 7) null else RideProfile(
                id = c[0],
                name = c[1],
                motorMaxA = c[2].toFloatOrNull() ?: 48f,
                battMaxA = c[3].toFloatOrNull() ?: 28f,
                fwMaxA = c[4].toFloatOrNull() ?: 9f,
                fwDutyPct = c[5].toIntOrNull() ?: 89,
                speedLimitKmh = c[6].toIntOrNull() ?: 1337
            )
        }.toList().ifEmpty { UserPrefs.defaultProfiles() }
}
