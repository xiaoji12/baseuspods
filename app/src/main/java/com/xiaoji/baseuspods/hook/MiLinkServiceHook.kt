package com.xiaoji.baseuspods.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Parcel
import android.os.ResultReceiver
import android.view.View
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.BaseusEarphones
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

@SuppressLint("MissingPermission", "StaticFieldLeak")
object MiLinkServiceHook : HookContext() {
    private const val FIND_RING_IDLE = 0
    private const val FIND_RING_START = 1
    private const val FIND_RING_CONFIRMED = 11
    private const val FIND_RING_SUCCESS = 100
    private const val FIND_RING_ACTIVE = 103
    private const val FIND_RING_FAILURE = 201
    private const val FIND_RING_CONFIRM_REQ = 231

    private val knownAddrs = linkedSetOf<String>()
    private val spatialByAddr = linkedMapOf<String, Int>()
    private var context: Context? = null
    private var receiverRegistered = false
    private var currentAddress: String? = null
    private var currentBattery = BatteryParams()
    @Volatile private var ringingAddress: String? = null
    private var lastController: Any? = null
    private var lastProfileCtx: Any? = null
    private var openDetail: WeakReference<View>? = null
    private var detailRefresh: Method? = null

    override fun onHook() {
        hookEntry()
        hookRuntime()
        hookDetailCards()
    }

    private fun hookEntry() {
        listOf(
            "com.xiaomi.mxbluetoothsdk.service.MxBluetoothService",
            "com.xiaomi.mxbluetoothsdk.manager.MxBluetoothManager",
        ).forEach { cls ->
            runCatching {
                hookBefore(findMethod(cls, "getInstanceForIsMiTWS", Context::class.java)) {
                    registerReceiver(args[0] as? Context)
                }
            }
        }
    }

    private fun hookRuntime() {
        val mxClasses = listOf(
            "com.xiaomi.mxbluetoothsdk.manager.MxBluetoothManager",
            "com.xiaomi.mxbluetoothsdk.service.MxBluetoothService",
        )
        mxClasses.forEach { cls ->
            hookDeviceResult(cls, "checkIsMiTWS") { 1 }
            hookDeviceResult(cls, "getDeviceId") { fakeDeviceId() }
            hookDeviceResult(cls, "getBatteryLevel") { 1 }
            hookDeviceResult(cls, "getAncState") { -1 }
            hookDeviceResult(cls, "getDeviceRunInfo") { 0 }
            hookDeviceResult(cls, "getWearStatus") { "0,0" }
            hookDeviceResult(cls, "isLeAudio") { false }
            hookDeviceResult(cls, "getSpatialMode") { miLinkSpatial(it.address) }
            hookSpatialSet(cls, "setSpatialMode")
            hookAddrResult(cls, "isMiTWS") { true }
            hookAddrResult(cls, "getRingFindState") { false }
        }

        val abc = "com.miui.headset.runtime.AncBatteryController"
        val pc = "com.miui.headset.runtime.ProfileContext"
        hookDeviceResult(pc, "getDeviceId") { fakeDeviceId() }
        hookDeviceResult(pc, "getBatteryLevel") { batteryLevels() }
        hookDeviceResult(pc, "getAudioSpatialEffectState") { miLinkSpatial(it.address) }
        hookDeviceResult(abc, "getDeviceId") { fakeDeviceId() }
        hookDeviceResult(abc, "getAncState") { -1 }
        hookDeviceResult(abc, "getBatteryLevelCache") { batteryLevels() }
        hookDeviceResult(abc, "getHeadsetPropertyBlock") { minBatteryPercent() }
        hookDeviceResult(abc, "getFindRingState") { findRingState(it.address) }
        hookDeviceResult(abc, "getMiAudioEffect") { miLinkSpatial(it.address) }

        hookHeadsetInfo("getDeviceId") { fakeDeviceId() }
        hookHeadsetInfo("component3") { fakeDeviceId() }
        hookHeadsetInfo("getPowers") { batteryLevels() }
        hookHeadsetInfo("component4") { batteryLevels() }
        hookHeadsetInfo("getMode") { -1 }
        hookHeadsetInfo("component5") { -1 }
        hookHeadsetInfo("getAudioEffectState") { spatialMode(it) }
        hookHeadsetInfo("component10") { spatialMode(it) }
        hookHeadsetInfo("getFindRingState") { findRingState(it) }
        hookHeadsetInfo("component11") { findRingState(it) }

        // Spatial write hooks
        runCatching {
            hookBefore(findMethod(abc, "setMiAudioEffect", BluetoothDevice::class.java, Int::class.javaPrimitiveType!!)) {
                val dev = args[0] as? BluetoothDevice ?: return@hookBefore
                if (!isTarget(dev)) return@hookBefore
                lastController = instance
                sendSpatial(dev, fromMiLinkSpatial(args[1] as? Int ?: 0))
                result = null
            }
        }
        runCatching {
            hookBefore(findMethod(abc, "setHeadTracking", BluetoothDevice::class.java)) {
                val dev = args[0] as? BluetoothDevice ?: return@hookBefore
                if (!isTarget(dev)) return@hookBefore
                lastController = instance
                sendSpatial(dev, ConfigManager.SPATIAL_CINEMA)
                result = 100
            }
        }
        runCatching {
            hookBefore(findMethod(pc, "setAudioEffectState", BluetoothDevice::class.java, String::class.java, Int::class.javaPrimitiveType!!)) {
                val dev = args[0] as? BluetoothDevice ?: return@hookBefore
                if (!isTarget(dev)) return@hookBefore
                lastProfileCtx = instance
                sendSpatial(dev, (args[2] as? Int ?: 0).coerceIn(0, 2))
                result = null
            }
        }
        runCatching {
            hookAfter(findMethodByParamCount("com.miui.headset.runtime.AncBatteryModel", "getDeviceSpatialType", 0)) {
                val dev = (callMethod(instance, "getBluetoothDevice") as? BluetoothDevice)?.takeIf(::isTarget) ?: return@hookAfter
                result = 1
            }
        }
    }

    private fun hookDetailCards() {
        val detailCls = listOf(
            "com.miui.circulateplus.world.headset.HeadSetsDetail",
            "com.miui.circulate.world.headset.HeadSetsDetail",
            "com.miui.circulate.world.detail.HeadSetsDetail",
        ).firstNotNullOfOrNull { findClassOrNull(it) }

        if (detailCls != null) {
            detailRefresh = detailCls.declaredMethods.firstOrNull {
                it.returnType == Void.TYPE && it.parameterTypes.isEmpty() && (it.name == "a0" || it.name.matches(Regex("m[0-9]+a0")))
            }?.apply { isAccessible = true }

            detailRefresh?.let { m ->
                runCatching {
                    hookAfter(m) {
                        val v = instance as? View ?: return@hookAfter
                        if (v.isAttachedToWindow) openDetail = WeakReference(v)
                    }
                }
            }
            runCatching {
                hookAfter(findMethod(detailCls.name, "onAttachedToWindow")) {
                    val v = instance as? View ?: return@hookAfter
                    openDetail = WeakReference(v)
                    registerReceiver(v.context)
                }
            }
        }

        val ctrlCls = "com.miui.circulateplus.world.headset.HeadsetServiceController"
        val infoCls = findClassOrNull("com.xiaomi.bluetooth.service.MiuiHeadsetInfo")
            ?: findClassOrNull("com.miui.headset.api.HeadsetInfo")
            ?: return

        runCatching {
            hookBefore(findMethod(ctrlCls, "getBluetoothDeviceFindRing", infoCls)) {
                val addr = (getObjectField(args[0], "deviceId") as? String) ?: return@hookBefore
                if (!isKnownAddr(addr)) return@hookBefore
                result = if (addr.equals(ringingAddress, ignoreCase = true)) FIND_RING_START else FIND_RING_IDLE
            }
        }
        runCatching {
            val m = findMethod(ctrlCls, "setFindRing", infoCls, Int::class.javaPrimitiveType!!)
            if (m.returnType == CompletableFuture::class.java) {
                hookBefore(m) {
                    val addr = (getObjectField(args[0], "deviceId") as? String) ?: return@hookBefore
                    if (!isKnownAddr(addr)) return@hookBefore
                    val state = args[1] as? Int ?: return@hookBefore
                    result = when (state) {
                        FIND_RING_START -> CompletableFuture.completedFuture(FIND_RING_CONFIRM_REQ)
                        FIND_RING_CONFIRMED -> sendFindEarbuds(addr, true)
                        FIND_RING_IDLE -> sendFindEarbuds(addr, false)
                        else -> CompletableFuture.completedFuture(FIND_RING_FAILURE)
                    }
                }
            }
        }
    }

    private fun hookDeviceResult(cls: String, method: String, block: (BluetoothDevice) -> Any) {
        runCatching {
            hookAfter(findMethod(cls, method, BluetoothDevice::class.java)) {
                val dev = args[0] as? BluetoothDevice ?: return@hookAfter
                if (!isTarget(dev)) return@hookAfter
                if (cls.endsWith("AncBatteryController")) lastController = instance
                if (cls.endsWith("ProfileContext")) lastProfileCtx = instance
                (getObjectField(instance, "context") as? Context)?.let(::registerReceiver)
                result = block(dev)
            }
        }
    }

    private fun hookAddrResult(cls: String, method: String, block: () -> Any) {
        runCatching {
            hookAfter(findMethod(cls, method, String::class.java)) {
                val addr = args[0] as? String ?: return@hookAfter
                if (isKnownAddr(addr)) result = block()
            }
        }
    }

    private fun hookSpatialSet(cls: String, method: String) {
        runCatching {
            hookBefore(findMethod(cls, method, BluetoothDevice::class.java, Int::class.javaPrimitiveType!!)) {
                val dev = args[0] as? BluetoothDevice ?: return@hookBefore
                if (!isTarget(dev)) return@hookBefore
                sendSpatial(dev, fromMiLinkSpatial(args[1] as? Int ?: 0))
                result = 1
            }
        }
    }

    private fun hookHeadsetInfo(method: String, block: (String) -> Any) {
        runCatching {
            hookAfter(findMethodByParamCount("com.miui.headset.api.HeadsetInfo", method, 0)) {
                val addr = listOf("getAddress", "component1").firstNotNullOfOrNull {
                    (callMethod(instance, it) as? String)?.takeIf(::isKnownAddr)
                } ?: return@hookAfter
                result = block(addr)
            }
        }
    }

    @Synchronized
    private fun registerReceiver(ctx: Context?) {
        if (ctx == null || receiverRegistered) return
        context = ctx.applicationContext ?: ctx
        val filter = IntentFilter().apply {
            addAction(Actions.PODS_CONNECTED)
            addAction(Actions.PODS_DISCONNECTED)
            addAction(Actions.BATTERY_CHANGED)
            addAction(Actions.SPATIAL_CHANGED)
            addAction(Actions.FIND_STATE_CHANGED)
            addAction(Actions.CONFIG_CHANGED)
        }
        context?.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.action) {
                    Actions.CONFIG_CHANGED -> refreshConfig()
                    Actions.PODS_CONNECTED -> {
                        val addr = intent.getStringExtra("address") ?: return
                        currentAddress = addr
                        knownAddrs += addr.uppercase()
                    }
                    Actions.PODS_DISCONNECTED -> {
                        val addr = intent.getStringExtra("address") ?: return
                        if (addr.equals(ringingAddress, ignoreCase = true)) ringingAddress = null
                        spatialByAddr.remove(addr.uppercase())
                    }
                    Actions.BATTERY_CHANGED -> {
                        val addr = intent.getStringExtra("address")
                        if (addr != null) {
                            currentAddress = addr
                            knownAddrs += addr.uppercase()
                        }
                        currentBattery = intent.getParcelableExtra("battery", BatteryParams::class.java) ?: currentBattery
                    }
                    Actions.SPATIAL_CHANGED -> {
                        val addr = intent.getStringExtra("address") ?: return
                        val mode = intent.getIntExtra("mode", 0).coerceIn(0, 2)
                        spatialByAddr[addr.uppercase()] = mode
                        notifyProperty(addr, 9)
                        refreshDetail()
                    }
                    Actions.FIND_STATE_CHANGED -> {
                        val addr = intent.getStringExtra("address") ?: return
                        val ringing = intent.getBooleanExtra("ringing", false)
                        ringingAddress = if (ringing) addr else if (addr.equals(ringingAddress, ignoreCase = true)) null else ringingAddress
                        notifyProperty(addr, 10)
                        refreshDetail()
                    }
                }
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
        context?.sendBroadcast(Intent(Actions.REFRESH_STATUS).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
    }

    private fun sendSpatial(device: BluetoothDevice, mode: Int) {
        val ctx = context ?: return
        spatialByAddr[device.address.uppercase()] = mode
        ctx.sendBroadcast(Intent(Actions.SPATIAL_SET).apply {
            putExtra("address", device.address)
            putExtra("mode", mode)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
    }

    private fun sendFindEarbuds(address: String, ring: Boolean): CompletableFuture<Int> {
        val ctx = context ?: return CompletableFuture.completedFuture(FIND_RING_FAILURE)
        val future = CompletableFuture<Int>()
        val rr = object : ResultReceiver(null) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                future.complete(if (code == Activity.RESULT_OK) FIND_RING_SUCCESS else FIND_RING_FAILURE)
            }
        }
        val p = Parcel.obtain()
        val remote = try {
            rr.writeToParcel(p, 0)
            p.setDataPosition(0)
            ResultReceiver.CREATOR.createFromParcel(p)
        } finally {
            p.recycle()
        }
        ctx.sendBroadcast(Intent(Actions.FIND_SET).apply {
            putExtra("address", address)
            putExtra("ring", ring)
            putExtra(Actions.EXTRA_RESULT_RECEIVER, remote)
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
        return future.completeOnTimeout(FIND_RING_FAILURE, 8, TimeUnit.SECONDS)
    }

    private fun notifyProperty(address: String, updateType: Int) {
        val dev = runCatching {
            context?.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address.uppercase())
        }.getOrNull() ?: return
        listOfNotNull(lastController, lastProfileCtx).forEach { target ->
            runCatching {
                val listener = getObjectField(target, "headsetPropertyChangeListener")
                callMethod(listener, "invoke", dev, updateType)
            }
        }
    }

    private fun refreshDetail() {
        val v = openDetail?.get() ?: return
        v.post { if (v.isAttachedToWindow) runCatching { detailRefresh?.invoke(v) } }
    }

    private fun isTarget(dev: BluetoothDevice): Boolean {
        val addr = runCatching { dev.address }.getOrNull()
        val hit = BaseusEarphones.isBaseusDevice(dev) || (addr != null && isKnownAddr(addr))
        if (hit && addr != null) {
            knownAddrs += addr.uppercase()
            currentAddress = addr
        }
        return hit
    }

    private fun isKnownAddr(addr: String): Boolean =
        addr.uppercase() in knownAddrs || addr.equals(currentAddress, ignoreCase = true)

    private fun batteryLevels(): List<Int> {
        val l = currentBattery.left?.takeIf { it.isConnected }?.battery?.coerceIn(0, 100) ?: -1
        val r = currentBattery.right?.takeIf { it.isConnected }?.battery?.coerceIn(0, 100) ?: -1
        val lc = if (currentBattery.left?.isConnected == true && currentBattery.left?.isCharging == true) 1 else 0
        val rc = if (currentBattery.right?.isConnected == true && currentBattery.right?.isCharging == true) 1 else 0
        return listOf(-1, l, r, 0, lc, rc)
    }

    private fun minBatteryPercent(): Int =
        listOfNotNull(currentBattery.left, currentBattery.right)
            .filter { it.isConnected }
            .minOfOrNull { it.battery.coerceIn(0, 100) } ?: 0

    private fun spatialMode(addr: String): Int = spatialByAddr[addr.uppercase()] ?: ConfigManager.SPATIAL_NORMAL

    private fun miLinkSpatial(addr: String): Int = when (spatialMode(addr)) {
        ConfigManager.SPATIAL_CINEMA -> 11
        ConfigManager.SPATIAL_MUSIC -> 1
        else -> 0
    }

    private fun fromMiLinkSpatial(mode: Int): Int = when (mode) {
        9, 11 -> ConfigManager.SPATIAL_CINEMA
        1 -> ConfigManager.SPATIAL_MUSIC
        else -> ConfigManager.SPATIAL_NORMAL
    }

    private fun findRingState(addr: String): Int =
        if (addr.equals(ringingAddress, ignoreCase = true)) FIND_RING_ACTIVE else FIND_RING_IDLE
}
