package com.xiaoji.baseuspods.hook

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.BaseusEarphones
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.PodParams
import com.xiaoji.baseuspods.rfcomm.BaseusRfcommController
import org.json.JSONObject
import java.lang.reflect.Method

@SuppressLint("MissingPermission")
class BluetoothUpstreamHeadsetHook : HookContext() {
    private val knownAddresses = linkedSetOf<String>()
    private val callbacks = linkedMapOf<IBinder, Any>()
    private val hookedBinders = linkedSetOf<String>()
    private val handler = Handler(Looper.getMainLooper())
    private var lastDevice: BluetoothDevice? = null
    private var context: Context? = null
    private var receiverRegistered = false
    private var currentBattery: BatteryParams? = null
    private var currentAddress: String? = null

    override fun onHook() {
        hookHeadsetService()
        hookNotificationUpstream()
    }

    private fun hookNotificationUpstream() {
        findClassOrNull("com.android.bluetooth.ble.app.MiuiBluetoothNotificationApi")?.let { cls ->
            runCatching {
                hookBefore(
                    cls.method("showNewConnectedToast", Int::class.java, Int::class.java, Int::class.java, Int::class.java, BluetoothDevice::class.java, String::class.java)
                ) {
                    val dev = args[4] as? BluetoothDevice
                    if (!isTarget(dev)) return@hookBefore
                    val bat = effectiveBattery() ?: return@hookBefore
                    val left = bat.left?.takeIf { it.isConnected }?.battery ?: (args[1] as? Int ?: 0)
                    val right = bat.right?.takeIf { it.isConnected }?.battery ?: (args[2] as? Int ?: 0)
                    val wear = wearState(bat, args[3] as? Int ?: 1)
                    val notif = currentMiuiNotification() ?: return@hookBefore
                    result = null
                    callMethod(notif, "showConnectedToast", args[0] as? Int ?: 2, left, right, wear, dev, args[5] as? String)
                }
            }
        }

        findClassOrNull("com.android.bluetooth.ble.app.MiuiBluetoothNotification")?.let { cls ->
            runCatching {
                hookBefore(cls.method("invokeStatusBar", Context::class.java, String::class.java, Bundle::class.java)) {
                    val bundle = args[2] as? Bundle
                    if (bundle?.getString("notifyId") == "headset_wear_notification") {
                        when (ConfigManager.current().islandMode) {
                            ConfigManager.ISLAND_OFF, ConfigManager.ISLAND_MODULE -> {
                                result = null
                                return@hookBefore
                            }
                            ConfigManager.ISLAND_OFFICIAL -> patchOfficialIslandBundle(bundle)
                        }
                    }
                }
            }
        }
    }

    private fun hookHeadsetService() {
        findClassOrNull("com.android.bluetooth.ble.app.headset.BluetoothHeadsetService")?.let { svc ->
            runCatching {
                hookAfter(svc.method("onBind", Intent::class.java)) {
                    registerReceiver(instance as? Context)
                    result?.javaClass?.let(::installBinderHooks)
                }
            }
            runCatching {
                hookAfter(svc.method("onCreate")) { registerReceiver(instance as? Context) }
            }
        }
        listOf("com.android.bluetooth.ble.app.headset.BinderC6776v", "com.android.bluetooth.ble.app.headset.v").forEach {
            findClassOrNull(it)?.let(::installBinderHooks)
        }
    }

    private fun installBinderHooks(cls: Class<*>) {
        if (!hookedBinders.add(cls.name)) return
        runCatching {
            hookBefore(cls.method("checkSupport", BluetoothDevice::class.java)) {
                val dev = args[0] as? BluetoothDevice
                if (!isTarget(dev)) return@hookBefore
                lastDevice = dev
                result = fakeSupport()
            }
        }
        hookAddrStr(cls, listOf("getDeviceInfo")) { fakeSupport() }
        hookAddrStr(cls, listOf("isSupportAudioSwitch", "mo19775z1", "z1")) { "1" }
        hookAddrBool(cls, listOf("isMiTWS", "mo19771O0", "O0"), true)
        hookAddrBool(cls, listOf("checkIsMiTWS", "mo19766B", "B"), true)
        hookAddrBool(cls, listOf("getRingFindState", "mo19772m0", "m0"), false)

        for (m in listOf("connect", "getDeviceConfig")) {
            runCatching {
                hookBefore(cls.method(m, BluetoothDevice::class.java)) {
                    val dev = args[0] as? BluetoothDevice
                    if (!isTarget(dev)) return@hookBefore
                    lastDevice = dev
                    result = null
                    requestStatus()
                    sendStatus(dev?.address)
                }
            }
        }

        runCatching {
            val cbCls = findClass("com.android.bluetooth.ble.app.IMiuiHeadsetCallback")
            hookBefore(cls.method("register", cbCls)) {
                val cb = args[0] ?: return@hookBefore
                if (lastDevice != null) {
                    (callMethod(cb, "asBinder") as? IBinder)?.let { callbacks[it] = cb }
                    result = null
                    requestStatus()
                    sendStatus(lastDevice?.address)
                }
            }
            hookBefore(cls.method("registerCallbackDevice", cbCls, BluetoothDevice::class.java)) {
                val cb = args[0] ?: return@hookBefore
                val dev = args[1] as? BluetoothDevice
                if (!isTarget(dev)) return@hookBefore
                lastDevice = dev
                (callMethod(cb, "asBinder") as? IBinder)?.let { callbacks[it] = cb }
                result = null
                requestStatus()
                sendStatus(dev?.address)
            }
            hookBefore(cls.method("unregister", cbCls, BluetoothDevice::class.java)) {
                val cb = args[0] ?: return@hookBefore
                val dev = args[1] as? BluetoothDevice
                if (!isTarget(dev)) return@hookBefore
                (callMethod(cb, "asBinder") as? IBinder)?.let { callbacks.remove(it) }
                result = null
            }
        }
    }

    private fun hookAddrStr(cls: Class<*>, names: List<String>, value: () -> String) {
        val m = names.firstNotNullOfOrNull { runCatching { cls.method(it, String::class.java) }.getOrNull() } ?: return
        runCatching {
            hookBefore(m) {
                val addr = args[0] as? String ?: return@hookBefore
                if (isKnownAddr(addr)) result = value()
            }
        }
    }

    private fun hookAddrBool(cls: Class<*>, names: List<String>, value: Boolean) {
        val m = names.firstNotNullOfOrNull { runCatching { cls.method(it, String::class.java) }.getOrNull() } ?: return
        runCatching {
            hookBefore(m) {
                val addr = args[0] as? String ?: return@hookBefore
                if (isKnownAddr(addr)) result = value
            }
        }
    }

    private fun registerReceiver(ctx: Context?) {
        if (ctx == null || receiverRegistered) return
        context = ctx.applicationContext ?: ctx
        val filter = IntentFilter().apply {
            addAction(Actions.PODS_CONNECTED)
            addAction(Actions.PODS_DISCONNECTED)
            addAction(Actions.BATTERY_CHANGED)
            addAction(Actions.CONFIG_CHANGED)
        }
        context?.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Actions.CONFIG_CHANGED -> refreshConfig()
                    Actions.PODS_CONNECTED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentAddress?.let { knownAddresses += it.uppercase() }
                    }
                    Actions.BATTERY_CHANGED -> {
                        currentAddress = intent.getStringExtra("address") ?: currentAddress
                        currentBattery = intent.getParcelableExtra("battery", BatteryParams::class.java) ?: currentBattery
                        currentAddress?.let { knownAddresses += it.uppercase() }
                    }
                }
                sendStatus(lastDevice?.address ?: currentAddress)
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
        requestStatus()
    }

    private fun sendStatus(address: String?) {
        if (address == null || callbacks.isEmpty()) return
        val payload = BaseusRfcommController.miuiRefreshPayload(effectiveBattery())
        handler.post {
            callbacks.values.toList().forEach { cb ->
                runCatching { callMethod(cb, "refreshStatus", address, payload) }
                    .onFailure { (callMethod(cb, "asBinder") as? IBinder)?.let { callbacks.remove(it) } }
            }
        }
    }

    private fun requestStatus() {
        if (packageName == "com.android.bluetooth") {
            BaseusRfcommController.queryStatus(reconnectIfNeeded = false)
        } else {
            context?.sendBroadcast(Intent(Actions.REFRESH_STATUS).apply {
                setPackage("com.android.bluetooth")
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            })
        }
    }

    private fun effectiveBattery(): BatteryParams? =
        runCatching { BaseusRfcommController.snapshot().battery }.getOrNull() ?: currentBattery

    private fun isTarget(dev: BluetoothDevice?): Boolean {
        if (dev == null) return false
        val addr = runCatching { dev.address }.getOrNull()
        val matched = BaseusEarphones.isBaseusDevice(dev) || (addr != null && isKnownAddr(addr))
        if (matched && addr != null) knownAddresses += addr.uppercase()
        return matched
    }

    private fun isKnownAddr(addr: String): Boolean =
        addr.uppercase() in knownAddresses || addr.equals(currentAddress, ignoreCase = true)

    private fun wearState(bat: BatteryParams, fallback: Int): Int {
        val l = bat.left?.isConnected == true
        val r = bat.right?.isConnected == true
        return when {
            l && r -> 1
            l -> 3
            r -> 2
            fallback != 0 -> fallback
            else -> 1
        }
    }

    private fun patchOfficialIslandBundle(bundle: Bundle) {
        val bat = effectiveBattery() ?: return
        val l = bat.left?.takeIf { it.isConnected }?.let { "${it.battery}%" }
        val r = bat.right?.takeIf { it.isConnected }?.let { "${it.battery}%" }
        if (l == null && r == null) return
        for (key in arrayOf("param", "island_param")) {
            val raw = bundle.getString(key) ?: continue
            runCatching {
                val json = JSONObject(raw)
                l?.let { putText(json.optJSONObject("left"), it) }
                r?.let { putText(json.optJSONObject("right"), it) }
                bundle.putString(key, json.toString())
            }
        }
    }

    private fun putText(area: JSONObject?, text: String) {
        area?.put("textParams", JSONObject().apply {
            put("text", text)
            put("textColor", -1)
            put("turnAnim", true)
        })
    }

    private fun currentMiuiNotification(): Any? = runCatching {
        findClass("com.android.bluetooth.ble.app.headset.BluetoothHeadsetService")
            .getField("mMiuiBluetoothNotification").apply { isAccessible = true }.get(null)
    }.getOrNull()

    private fun Class<*>.method(name: String, vararg types: Class<*>): Method =
        getDeclaredMethod(name, *types).apply { isAccessible = true }
}
