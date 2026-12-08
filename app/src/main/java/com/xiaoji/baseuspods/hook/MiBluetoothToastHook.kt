package com.xiaoji.baseuspods.hook

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.Looper
import com.xiaoji.baseuspods.BuildConfig
import com.xiaoji.baseuspods.R
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.ArtworkSlot
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.FocusIslandUtil
import com.xiaoji.baseuspods.core.MiuiStrongToastUtil
import com.xiaoji.baseuspods.core.PodImageStore
import com.xiaoji.baseuspods.core.SystemApisUtils
import com.xiaoji.baseuspods.core.SystemApisUtils.cancelAsUserCompat
import com.xiaoji.baseuspods.core.SystemApisUtils.notifyAsUserCompat
import com.xzakota.hyper.notification.focus.FocusNotification
import org.json.JSONObject

@SuppressLint("MissingPermission", "WrongConstant")
object MiBluetoothToastHook : HookContext() {
    private var receiverRegistered = false
    private var lastOfficialShape: Pair<Boolean, Boolean>? = null

    override fun onHook() {
        hookNotifCtor(Context::class.java, Looper::class.java)
        runCatching {
            hookNotifCtor(Looper::class.java, findClass("com.android.bluetooth.ble.app.headset.BluetoothHeadsetService"))
        }
    }

    private fun hookNotifCtor(vararg types: Class<*>) {
        runCatching {
            hookConstructorAfter(findConstructor("com.android.bluetooth.ble.app.MiuiBluetoothNotification", *types)) {
                val ctx = args.filterIsInstance<Context>().firstOrNull()
                    ?: (getObjectField(instance, "mContext") as? Context)
                    ?: return@hookConstructorAfter
                registerReceiver(ctx)
            }
        }
    }

    private fun registerReceiver(context: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Actions.SEND_ISLAND)
            addAction(Actions.UPDATE_NOTIFICATION)
            addAction(Actions.CANCEL_NOTIFICATION)
            addAction(Actions.CONFIG_CHANGED)
        }
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Actions.CONFIG_CHANGED -> refreshConfig()
                    Actions.SEND_ISLAND -> {
                        val bat = intent.getParcelableExtra("battery", BatteryParams::class.java) ?: return
                        when (ConfigManager.current().islandMode) {
                            ConfigManager.ISLAND_MODULE -> FocusIslandUtil.showBatteryIsland(
                                context, prefs, bat, intent.getStringExtra("device_name"),
                            )
                            ConfigManager.ISLAND_OFFICIAL -> {
                                MiuiStrongToastUtil.showOfficialConnectToast(context, bat)
                                lastOfficialShape = (bat.left?.isConnected == true) to (bat.right?.isConnected == true)
                            }
                        }
                    }
                    Actions.UPDATE_NOTIFICATION -> {
                        val bat = intent.getParcelableExtra("battery", BatteryParams::class.java) ?: return
                        val dev = intent.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        val cfg = ConfigManager.current()
                        if (!cfg.focusNotification) {
                            cancelNotification(context, dev)
                            return
                        }
                        if (cfg.islandMode == ConfigManager.ISLAND_OFFICIAL) {
                            val shape = (bat.left?.isConnected == true) to (bat.right?.isConnected == true)
                            if (lastOfficialShape == null || lastOfficialShape != shape) {
                                MiuiStrongToastUtil.showOfficialConnectToast(context, bat)
                                lastOfficialShape = shape
                            }
                        }
                        showNotification(context, dev, bat)
                    }
                    Actions.CANCEL_NOTIFICATION -> {
                        val dev = intent.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        cancelNotification(context, dev)
                        MiuiStrongToastUtil.hideOfficialToast(context)
                        lastOfficialShape = null
                    }
                }
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
        context.sendBroadcast(Intent(Actions.REFRESH_STATUS).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
    }

    private fun showNotification(context: Context, device: BluetoothDevice, battery: BatteryParams) {
        runCatching {
            val address = device.address
            val alias = device.alias?.takeIf { it.isNotBlank() } ?: device.name ?: "Baseus Bass BC1 Lite"
            val lLabel = context.resources.getIdentifier("miheadset_notification_LeftEar", "string", "com.xiaomi.bluetooth")
                .takeIf { it != 0 }?.let { context.resources.getString(it) } ?: "L "
            val rLabel = context.resources.getIdentifier("miheadset_notification_RightEar", "string", "com.xiaomi.bluetooth")
                .takeIf { it != 0 }?.let { context.resources.getString(it) } ?: "R "

            val parts = buildList {
                battery.left?.takeIf { it.isConnected }?.let {
                    add("$lLabel${it.battery}%${if (it.isCharging) "⚡" else ""}")
                }
                battery.right?.takeIf { it.isConnected }?.let {
                    add("$rLabel${it.battery}%${if (it.isCharging) "⚡" else ""}")
                }
            }
            val contentText = parts.joinToString(" ")

            val nm = context.getSystemService("notification") as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel("BTHeadset$address", alias, NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    setAllowBubbles(true)
                }
            )

            val modCtx = context.createPackageContext(BuildConfig.APPLICATION_ID, Context.CONTEXT_IGNORE_SECURITY)
            val bmp = PodImageStore.loadRemoteBitmap(context, prefs, ArtworkSlot.BOX)
                ?: BitmapFactory.decodeResource(modCtx.resources, R.drawable.img_box)
                ?: return
            val icon = Icon.createWithBitmap(bmp)

            val clickPi = PendingIntent.getActivity(
                context, 0,
                Intent(Actions.SHOW_POPUP).apply {
                    setClassName(BuildConfig.APPLICATION_ID, "${BuildConfig.APPLICATION_ID}.ui.PopupActivity")
                    putExtra("device", device)
                    putExtra("address", address)
                    putExtra("device_name", alias)
                    putExtra("battery", battery)
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

            val disconnectIntent = Intent("com.android.bluetooth.headset.notification").apply {
                putExtra("btData", Bundle().apply { putParcelable("Device", device) })
                putExtra("disconnect", "1")
                setIdentifier("BTHeadset$address")
            }

            val focusExtras = FocusNotification.buildV3 {
                val logo = createPicture("key_headset", icon)
                enableFloat = true
                ticker = alias
                updatable = true
                iconTextInfo {
                    animIconInfo { type = 0; src = logo }
                    title = alias
                    content = contentText
                }
                island {
                    islandProperty = 1
                    bigIslandArea {
                        imageTextInfoLeft {
                            type = 1
                            picInfo { type = 1; pic = logo }
                        }
                        imageTextInfoRight {
                            type = 2
                            textInfo { title = alias; content = contentText }
                        }
                    }
                }
                textButton {
                    addActionInfo {
                        val label = modCtx.getString(R.string.notification_btn_disconnect)
                        val act = Notification.Action.Builder(
                            Icon.createWithResource(context, android.R.drawable.ic_delete),
                            label,
                            PendingIntent.getBroadcast(context, 2, disconnectIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
                        ).build()
                        action = createAction("key_disconnect", act)
                        actionTitle = label
                    }
                }
            }

            if (focusExtras != null) {
                val aod = buildList {
                    battery.left?.takeIf { it.isConnected }?.let { add("L ${it.battery}%") }
                    battery.right?.takeIf { it.isConnected }?.let { add("R ${it.battery}%") }
                }.joinToString(" | ")
                runCatching {
                    val json = JSONObject(focusExtras.getString("miui.focus.param") ?: "{}")
                    val pv2 = json.optJSONObject("param_v2") ?: JSONObject()
                    pv2.put("aodTitle", aod)
                    pv2.put("aodPic", "key_headset")
                    json.put("param_v2", pv2)
                    focusExtras.putString("miui.focus.param", json.toString())
                }
            }

            val builder = Notification.Builder(context, "BTHeadset$address")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setWhen(0L)
                .setTicker(alias)
                .setContentTitle(alias)
                .setContentText(contentText)
                .setContentIntent(clickPi)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
            focusExtras?.let { builder.addExtras(it) }
            nm.notifyAsUserCompat("BTHeadset$address", 10003, builder.build(), SystemApisUtils.userAll())
        }
    }

    private fun cancelNotification(context: Context, device: BluetoothDevice) {
        runCatching {
            val nm = context.getSystemService("notification") as NotificationManager
            nm.cancelAsUserCompat("BTHeadset${device.address}", 10003, SystemApisUtils.userAll())
        }
    }
}
