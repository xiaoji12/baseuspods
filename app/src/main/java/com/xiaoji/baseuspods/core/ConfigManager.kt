package com.xiaoji.baseuspods.core

import android.content.SharedPreferences

data class ModuleConfig(
    val focusNotification: Boolean = true,
    val connectionPopup: Boolean = true,
    val islandMode: Int = ConfigManager.ISLAND_MODULE,
    val forceHeadsetIcon: Boolean = true,
    val fakeDeviceId: String = ConfigManager.DEFAULT_FAKE_DEVICE_ID,
)

object ConfigManager {
    const val PREFS_NAME = "baseuspods_prefs"
    const val DEFAULT_FAKE_DEVICE_ID = "01070001"

    const val ISLAND_OFF = 0
    const val ISLAND_MODULE = 1
    const val ISLAND_OFFICIAL = 2

    const val SPATIAL_NORMAL = 0
    const val SPATIAL_MUSIC = 1
    const val SPATIAL_CINEMA = 2

    const val KEY_FOCUS_NOTIFICATION = "focus_notification"
    const val KEY_CONNECTION_POPUP = "connection_popup"
    const val KEY_ISLAND_MODE = "island_mode"
    const val KEY_FORCE_HEADSET_ICON = "force_headset_icon"
    const val KEY_FAKE_DEVICE_ID = "fake_device_id"

    @Volatile
    private var cached = ModuleConfig()

    fun current(): ModuleConfig = cached

    fun refresh(prefs: SharedPreferences): ModuleConfig {
        val cfg = ModuleConfig(
            focusNotification = prefs.getBoolean(KEY_FOCUS_NOTIFICATION, true),
            connectionPopup = prefs.getBoolean(KEY_CONNECTION_POPUP, true),
            islandMode = prefs.getInt(KEY_ISLAND_MODE, ISLAND_MODULE).coerceIn(ISLAND_OFF, ISLAND_OFFICIAL),
            forceHeadsetIcon = prefs.getBoolean(KEY_FORCE_HEADSET_ICON, true),
            fakeDeviceId = prefs.getString(KEY_FAKE_DEVICE_ID, DEFAULT_FAKE_DEVICE_ID)
                ?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_FAKE_DEVICE_ID,
        )
        cached = cfg
        return cfg
    }

    fun save(prefs: SharedPreferences, cfg: ModuleConfig) {
        cached = cfg
        prefs.edit()
            .putBoolean(KEY_FOCUS_NOTIFICATION, cfg.focusNotification)
            .putBoolean(KEY_CONNECTION_POPUP, cfg.connectionPopup)
            .putInt(KEY_ISLAND_MODE, cfg.islandMode)
            .putBoolean(KEY_FORCE_HEADSET_ICON, cfg.forceHeadsetIcon)
            .putString(KEY_FAKE_DEVICE_ID, cfg.fakeDeviceId)
            .apply()
    }

    fun fakeSupport(): String = "7340033,${cached.fakeDeviceId}"
}
