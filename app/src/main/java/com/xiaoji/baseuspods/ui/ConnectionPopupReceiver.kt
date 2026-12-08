package com.xiaoji.baseuspods.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager

class ConnectionPopupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences(ConfigManager.PREFS_NAME, Context.MODE_PRIVATE)
        if (!ConfigManager.refresh(prefs).connectionPopup) return
        val popupIntent = Intent(context, PopupActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("address", intent.getStringExtra("address"))
            putExtra("device_name", intent.getStringExtra("device_name"))
            putExtra("battery", intent.getParcelableExtra("battery", BatteryParams::class.java))
            putExtra("spatial_mode", intent.getIntExtra("spatial_mode", ConfigManager.SPATIAL_NORMAL))
        }
        runCatching { context.startActivity(popupIntent) }
    }
}
