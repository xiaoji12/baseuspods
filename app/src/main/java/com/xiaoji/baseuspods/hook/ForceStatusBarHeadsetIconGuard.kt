package com.xiaoji.baseuspods.hook

import android.annotation.SuppressLint
import android.app.Application
import android.app.StatusBarManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.BaseusEarphones
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.SystemApisUtils.setIconVisibilityCompat
import java.util.Collections

@SuppressLint("MissingPermission", "StaticFieldLeak")
object ForceStatusBarHeadsetIconGuard : HookContext() {
    private const val HEADSET_SLOT = "wireless_headset"
    private const val ACTION_HFP = "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED"
    private const val ACTION_A2DP = "android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED"

    @Volatile private var appContext: Context? = null
    @Volatile private var allowHideUntil = 0L
    private val connectedAddrs = Collections.synchronizedSet(mutableSetOf<String>())
    private var receiver: BroadcastReceiver? = null

    fun allowModuleHide(durationMs: Long = 1500L) {
        allowHideUntil = SystemClock.uptimeMillis() + durationMs
    }

    override fun onHook() {
        runCatching {
            hookAfter(findMethod("android.app.Application", "onCreate")) {
                (instance as? Application)?.let(::onContext)
            }
        }
        runCatching { currentApplication()?.let(::onContext) }

        runCatching {
            findClass("android.app.StatusBarManager").declaredMethods
                .filter { it.name == "setIconVisibility" && it.parameterTypes.firstOrNull() == String::class.java }
                .forEach { method ->
                    method.isAccessible = true
                    hookBefore(method) {
                        val slot = args.getOrNull(0) as? String ?: return@hookBefore
                        val visible = args.getOrNull(1) as? Boolean ?: return@hookBefore
                        if (slot == HEADSET_SLOT && !visible && shouldSuppressHide()) {
                            result = null
                        }
                    }
                }
        }
    }

    private fun shouldSuppressHide(): Boolean {
        if (SystemClock.uptimeMillis() < allowHideUntil) return false
        if (!ConfigManager.current().forceHeadsetIcon) return false
        return isBaseusConnected()
    }

    private fun applyIcon(visible: Boolean) {
        val ctx = appContext ?: currentApplication() ?: return
        val sbm = runCatching { ctx.getSystemService(StatusBarManager::class.java) }.getOrNull()
            ?: runCatching { ctx.getSystemService("statusbar") as? StatusBarManager }.getOrNull()
            ?: return
        runCatching { sbm.setIconVisibilityCompat(HEADSET_SLOT, visible) }
    }

    private fun onContext(ctx: Context) {
        val first = appContext == null
        if (first) appContext = ctx.applicationContext ?: ctx
        if (receiver == null) {
            val r = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, intent: Intent) {
                    when (intent.action) {
                        Actions.CONFIG_CHANGED -> {
                            refreshConfig()
                            if (isBaseusConnected()) applyIcon(ConfigManager.current().forceHeadsetIcon)
                        }
                        else -> {
                            val dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) ?: return
                            if (!BaseusEarphones.isBaseusDevice(dev)) return
                            val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_DISCONNECTED)
                            val addr = runCatching { dev.address }.getOrNull()?.uppercase() ?: return
                            if (state == BluetoothProfile.STATE_CONNECTED) {
                                connectedAddrs += addr
                                if (shouldSuppressHide()) applyIcon(true)
                            } else if (state == BluetoothProfile.STATE_DISCONNECTED || state == BluetoothProfile.STATE_DISCONNECTING) {
                                connectedAddrs -= addr
                            }
                        }
                    }
                }
            }
            val filter = IntentFilter().apply {
                addAction(ACTION_HFP)
                addAction(ACTION_A2DP)
                addAction(Actions.CONFIG_CHANGED)
            }
            runCatching {
                ctx.registerReceiver(r, filter, Context.RECEIVER_EXPORTED)
                receiver = r
            }
        }
        if (first && shouldSuppressHide()) applyIcon(true)
    }

    private fun isBaseusConnected(): Boolean {
        if (connectedAddrs.isNotEmpty()) return true
        val ctx = appContext ?: currentApplication() ?: return false
        val mgr = runCatching { ctx.getSystemService(BluetoothManager::class.java) }.getOrNull()
        if (mgr != null) {
            for (p in intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
                if (runCatching { mgr.getConnectedDevices(p) }.getOrDefault(emptyList()).any { BaseusEarphones.isBaseusDevice(it) }) {
                    return true
                }
            }
        }
        for ((cls, getter) in listOf(
            "com.android.bluetooth.a2dp.A2dpService" to "getA2dpService",
            "com.android.bluetooth.hfp.HeadsetService" to "getHeadsetService",
        )) {
            val list = runCatching {
                val svc = findMethod(cls, getter).invoke(null)
                (callMethod(svc, "getConnectedDevices") as? List<*>)?.filterIsInstance<BluetoothDevice>().orEmpty()
            }.getOrDefault(emptyList())
            if (list.any { BaseusEarphones.isBaseusDevice(it) }) return true
        }
        return false
    }

    private fun currentApplication(): Context? = runCatching {
        Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication")
            .apply { isAccessible = true }.invoke(null) as? Context
    }.getOrNull()
}
