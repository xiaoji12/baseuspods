package com.xiaoji.baseuspods.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import com.xiaoji.baseuspods.BuildConfig
import com.xiaoji.baseuspods.R
import com.xzakota.hyper.notification.focus.FocusNotification
import org.json.JSONArray
import org.json.JSONObject

@SuppressLint("WrongConstant")
object FocusIslandUtil {
    private const val CHANNEL_ID = "baseuspods_focus_island"
    private const val CHANNEL_NAME = "Baseuspods Battery"
    private const val NOTIFICATION_ID = 10086
    private const val DISMISS_DELAY_MS = 4000L
    private const val GREEN = "#34C759"
    private const val TRACK_LIGHT = "#1A000000"
    private const val TRACK_DARK = "#29FFFFFF"

    fun showBatteryIsland(
        context: Context,
        prefs: SharedPreferences,
        battery: BatteryParams,
        deviceName: String?,
    ): Boolean = runCatching {
        val leftOn = battery.left?.isConnected == true
        val rightOn = battery.right?.isConnected == true
        if (!leftOn && !rightOn) return false

        val leftText = if (leftOn) "${battery.left!!.battery}" else "-"
        val rightText = if (rightOn) "${battery.right!!.battery}" else "-"
        val leftBmp = PodImageStore.loadRemoteBitmap(context, prefs, ArtworkSlot.LEFT) ?: return false
        val rightBmp = PodImageStore.loadRemoteBitmap(context, prefs, ArtworkSlot.RIGHT) ?: return false
        val boxBmp = PodImageStore.loadRemoteBitmap(context, prefs, ArtworkSlot.BOX)

        val density = context.resources.displayMetrics.density
        val leftIcon = Icon.createWithBitmap(leftBmp)
        val rightIcon = Icon.createWithBitmap(rightBmp)
        val leftRingIcon = Icon.createWithBitmap(fitRing(leftBmp, density))
        val rightRingIcon = Icon.createWithBitmap(fitRing(rightBmp, density))
        val boxIcon = boxBmp?.let { Icon.createWithBitmap(it) }

        val modCtx = runCatching {
            context.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrNull()
        val expandedTitle = modCtx?.getString(R.string.island_expanded_title).orEmpty()
        val titleName = deviceName?.takeIf { it.isNotBlank() } ?: "Baseus Bass BC1 Lite"

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setAllowBubbles(true)
            }
        )

        val parts = buildList {
            if (leftOn) add("L: ${battery.left!!.battery}%")
            if (rightOn) add("R: ${battery.right!!.battery}%")
        }
        val contentText = parts.joinToString("  ")

        val extras = FocusNotification.buildV3 {
            val picLeft = createPicture("key_pic_left", leftIcon)
            val picRight = createPicture("key_pic_right", rightIcon)
            val picBox = boxIcon?.let { createPicture("key_pic_box", it) } ?: picLeft
            val picLeftAct = createPicture("key_pic_l_act", leftRingIcon)
            val picRightAct = createPicture("key_pic_r_act", rightRingIcon)

            enableFloat = true
            ticker = "Baseuspods"
            tickerPic = picLeft
            isShowNotification = false
            islandFirstFloat = false

            island {
                islandProperty = 1
                bigIslandArea {
                    imageTextInfoLeft {
                        type = 1
                        picInfo { type = 1; pic = picLeft }
                        textInfo { title = leftText; content = "%" }
                    }
                    imageTextInfoRight {
                        type = 2
                        picInfo { type = 1; pic = picRight }
                        textInfo { title = rightText; content = "%" }
                    }
                }
                shareData {
                    title = titleName
                    content = contentText
                    shareContent = contentText
                }
            }

            chatInfo {
                picProfile = picBox
                picProfileDark = picBox
                title = expandedTitle
                content = titleName
            }
            actions {
                addActionInfo {
                    type = 1
                    actionIcon = picLeftAct
                    actionIconDark = picLeftAct
                    progressInfo {
                        progress = if (leftOn) battery.left!!.battery.coerceIn(0, 100) else 0
                        colorProgress = GREEN
                    }
                }
                addActionInfo {
                    type = 1
                    actionIcon = picRightAct
                    actionIconDark = picRightAct
                    progressInfo {
                        progress = if (rightOn) battery.right!!.battery.coerceIn(0, 100) else 0
                        colorProgress = GREEN
                    }
                }
            }
        } ?: return false

        patchProgressColors(extras)

        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle(titleName)
            .setContentText(contentText)
            .setTicker("Baseuspods")
            .addExtras(extras)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { nm.cancel(NOTIFICATION_ID) }
        }, DISMISS_DELAY_MS)
        true
    }.getOrDefault(false)

    private fun fitRing(source: Bitmap, density: Float): Bitmap {
        val size = (24f * density).toInt().coerceAtLeast(24)
        val inner = (size * 0.72f).toInt().coerceAtLeast(1)
        val scale = minOf(inner.toFloat() / source.width, inner.toFloat() / source.height)
        val w = (source.width * scale).toInt().coerceAtLeast(1)
        val h = (source.height * scale).toInt().coerceAtLeast(1)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(
            source, null,
            Rect((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2),
            Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true },
        )
        return out
    }

    private fun patchProgressColors(extras: android.os.Bundle) {
        runCatching {
            val actionsStr = extras.getString("miui.focus.actions")
            if (actionsStr != null) {
                val arr = JSONArray(actionsStr)
                styleArray(arr)
                extras.putString("miui.focus.actions", arr.toString())
                return
            }
            val root = JSONObject(extras.getString("miui.focus.param") ?: return)
            val arr = root.optJSONObject("param_v2")?.optJSONArray("actions") ?: return
            styleArray(arr)
            extras.putString("miui.focus.param", root.toString())
        }
    }

    private fun styleArray(arr: JSONArray) {
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i)?.optJSONObject("progressInfo") ?: continue
            p.put("colorProgress", GREEN)
            p.put("colorProgressDark", GREEN)
            p.put("colorProgressEnd", TRACK_LIGHT)
            p.put("colorProgressEndDark", TRACK_DARK)
            p.put("isCCW", true)
            p.put("isAutoProgress", false)
        }
    }
}
