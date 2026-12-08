package com.xiaoji.baseuspods.ui

import android.app.Application
import android.content.Intent
import android.content.SharedPreferences
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.ArtworkSlot
import com.xiaoji.baseuspods.core.ConfigManager
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

class BaseusApp : Application(), XposedServiceHelper.OnServiceListener {
    override fun onCreate() {
        super.onCreate()
        ConfigManager.refresh(getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE))
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        xposedService = service
        syncPrefsToXposed(getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE), service)
        listeners.forEach { it(service) }
    }

    override fun onServiceDied(service: XposedService) {
        if (xposedService == service) {
            xposedService = null
            listeners.forEach { it(null) }
        }
    }

    companion object {
        @Volatile
        var xposedService: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

        fun addServiceListener(listener: (XposedService?) -> Unit) {
            listeners += listener
            listener(xposedService)
        }

        fun removeServiceListener(listener: (XposedService?) -> Unit) {
            listeners -= listener
        }

        fun syncPrefsToXposed(local: SharedPreferences, service: XposedService? = xposedService) {
            val remote = runCatching { service?.getRemotePreferences(ConfigManager.PREFS_NAME) }.getOrNull() ?: return
            val cfg = ConfigManager.refresh(local)
            val editor = remote.edit()
                .putBoolean(ConfigManager.KEY_FOCUS_NOTIFICATION, cfg.focusNotification)
                .putBoolean(ConfigManager.KEY_CONNECTION_POPUP, cfg.connectionPopup)
                .putInt(ConfigManager.KEY_ISLAND_MODE, cfg.islandMode)
                .putBoolean(ConfigManager.KEY_FORCE_HEADSET_ICON, cfg.forceHeadsetIcon)
                .putString(ConfigManager.KEY_FAKE_DEVICE_ID, cfg.fakeDeviceId)
            ArtworkSlot.entries.forEach { slot ->
                val v = local.getString(slot.prefKey, null)
                if (v == null) editor.remove(slot.prefKey) else editor.putString(slot.prefKey, v)
            }
            editor.apply()
        }

        fun notifyConfigChanged(app: Application) {
            syncPrefsToXposed(app.getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE))
            listOf("com.android.bluetooth", "com.milink.service", "com.xiaomi.bluetooth").forEach { pkg ->
                app.sendBroadcast(Intent(Actions.CONFIG_CHANGED).apply {
                    setPackage(pkg)
                    addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                })
            }
        }
    }
}
