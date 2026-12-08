package com.xiaoji.baseuspods.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject
import java.io.File

@SuppressLint("WrongConstant")
object MiuiStrongToastUtil {
    private const val OFFICIAL_DURATION_MS = 5000L
    private var officialPostedAt = 0L

    fun sendIslandBroadcast(context: Context, battery: BatteryParams, device: BluetoothDevice?) {
        context.sendBroadcast(Intent(Actions.SEND_ISLAND).apply {
            putExtra("battery", battery)
            putExtra("address", device?.address.orEmpty())
            putExtra("device_name", runCatching { device?.alias ?: device?.name }.getOrNull().orEmpty())
            setPackage("com.xiaomi.bluetooth")
        })
    }

    fun sendNotificationUpdate(context: Context, battery: BatteryParams, device: BluetoothDevice) {
        context.sendBroadcast(Intent(Actions.UPDATE_NOTIFICATION).apply {
            putExtra("battery", battery)
            putExtra("device", device)
            setPackage("com.xiaomi.bluetooth")
        })
    }

    fun sendNotificationCancel(context: Context, device: BluetoothDevice) {
        context.sendBroadcast(Intent(Actions.CANCEL_NOTIFICATION).apply {
            putExtra("device", device)
            setPackage("com.xiaomi.bluetooth")
        })
    }

    fun showOfficialConnectToast(context: Context, battery: BatteryParams) {
        if (!SystemApisUtils.isHyperOS) return
        val leftPod = battery.left?.takeIf { it.isConnected }
        val rightPod = battery.right?.takeIf { it.isConnected }
        if (leftPod == null && rightPod == null) return
        val leftClip = officialClipUri(context, if (leftPod != null) "earphone_left_inear" else "earphone_left_no_inear") ?: return
        val rightClip = officialClipUri(context, if (rightPod != null) "earphone_right_inear" else "earphone_right_no_inear") ?: return

        fun sideJson(clip: String, pod: PodParams?, forIsland: Boolean): JSONObject = JSONObject().apply {
            put("iconParams", JSONObject().apply {
                put("category", "raw")
                put("iconFormat", "mp4")
                put("iconResName", clip)
                put("iconType", if (forIsland) 0 else 1)
            })
            if (pod != null) {
                put("textParams", JSONObject().apply {
                    put("text", "${pod.battery.coerceIn(0, 100)}%")
                    put("textColor", when {
                        pod.isCharging -> Color.GREEN
                        pod.battery <= 20 -> Color.RED
                        else -> Color.WHITE
                    })
                    if (forIsland) put("turnAnim", true) else put("viewFlags", 0)
                })
            }
        }

        val toastJson = JSONObject().apply {
            put("left", sideJson(leftClip, leftPod, forIsland = false))
            put("right", sideJson(rightClip, rightPod, forIsland = false))
        }.toString()
        val islandJson = JSONObject().apply {
            put("left", sideJson(leftClip, leftPod, forIsland = true))
            put("right", sideJson(rightClip, rightPod, forIsland = true))
        }.toString()

        val bundle = Bundle().apply {
            putString("package_name", "com.xiaomi.bluetooth")
            putString("strong_toast_category", "video_text_text_video")
            putLong("duration", OFFICIAL_DURATION_MS)
            putString("param", toastJson)
            putString("island_param", islandJson)
            putString("notifyId", "headset_wear_notification")
            putString("status_bar_strong_toast", "show_custom_strong_toast")
            putFloat("level", 0f)
            putBoolean("rapid_rate", false)
            putBoolean("charge", false)
            putLong("strong_toast_action_time", System.currentTimeMillis())
        }
        runCatching {
            val service = context.getSystemService("statusbar")
            service.javaClass.getMethod("setStatus", Int::class.javaPrimitiveType, String::class.java, Bundle::class.java)
                .invoke(service, 1, "strong_toast_action", bundle)
            officialPostedAt = System.currentTimeMillis()
        }
    }

    fun hideOfficialToast(context: Context) {
        if (!SystemApisUtils.isHyperOS) return
        if (officialPostedAt == 0L || System.currentTimeMillis() - officialPostedAt > OFFICIAL_DURATION_MS) return
        officialPostedAt = 0L
        val bundle = Bundle().apply {
            putString("package_name", "com.xiaomi.bluetooth")
            putString("status_bar_strong_toast", "hide_strong_toast")
        }
        runCatching {
            val service = context.getSystemService("statusbar")
            service.javaClass.getMethod("setStatus", Int::class.javaPrimitiveType, String::class.java, Bundle::class.java)
                .invoke(service, 1, "strong_toast_action", bundle)
        }
    }

    private fun officialClipUri(context: Context, name: String): String? {
        val file = File(context.filesDir, "$name.mp4")
        if (!file.exists() || file.length() == 0L) {
            val resId = listOf(name, name.removeSuffix("_inear")).firstNotNullOfOrNull { candidate ->
                context.resources.getIdentifier(candidate, "raw", context.packageName).takeIf { it != 0 }
            } ?: return null
            val ok = runCatching {
                context.resources.openRawResource(resId).use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                file.setReadable(true, false)
            }.isSuccess
            if (!ok) return null
        }
        val uri = "content://com.xiaomi.bluetooth.fileprovider/internal_files/$name.mp4"
        runCatching { context.grantUriPermission("com.android.systemui", Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        return uri
    }
}
