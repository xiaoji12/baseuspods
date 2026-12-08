package com.xiaoji.baseuspods.hook

import android.annotation.SuppressLint
import android.app.StatusBarManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.BaseusEarphones
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.SystemApisUtils.setIconVisibilityCompat
import com.xiaoji.baseuspods.rfcomm.BaseusRfcommController

@SuppressLint("MissingPermission", "StaticFieldLeak")
object HeadsetStateDispatcher : HookContext() {
    private const val TAG = "Baseuspods-BT"
    private const val ADAPTER_SERVICE = "com.android.bluetooth.btservice.AdapterService"
    private const val A2DP_SERVICE = "com.android.bluetooth.a2dp.A2dpService"

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var adapterContext: Context? = null
    @Volatile private var receiverRegistered = false
    @Volatile private var checkedExisting = false

    override fun onHook() {
        runCatching {
            hookAfter(findMethod(ADAPTER_SERVICE, "onCreate")) {
                adapterContext = instance as? Context
                registerReceiver(adapterContext)
            }
        }

        runCatching {
            hookAfter(findMethodByParamCount(A2DP_SERVICE, "handleConnectionStateChanged", 3)) {
                val device = args[0] as? BluetoothDevice ?: return@hookAfter
                val fromState = args[1] as? Int ?: return@hookAfter
                val currState = args[2] as? Int ?: return@hookAfter
                if (currState == fromState) return@hookAfter

                val handler = (getObjectField(instance, "mHandler") as? Handler) ?: mainHandler
                handler.post {
                    val ctx = (instance as? ContextWrapper) ?: adapterContext ?: return@post
                    registerReceiver(ctx)
                    if (!BaseusEarphones.isBaseusDevice(device)) return@post
                    when (currState) {
                        BluetoothHeadset.STATE_CONNECTED -> {
                            showHeadsetIcon(ctx)
                            BaseusRfcommController.connectPod(ctx, device, prefs)
                        }
                        BluetoothHeadset.STATE_DISCONNECTING,
                        BluetoothHeadset.STATE_DISCONNECTED -> {
                            hideHeadsetIcon(ctx)
                            BaseusRfcommController.disconnectPod(ctx, device)
                        }
                    }
                }
            }
        }.onFailure { HookLog.w(TAG, "A2dpService hook skipped", it) }
    }

    private fun registerReceiver(ctx: Context?) {
        if (ctx == null || receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Actions.UI_INIT)
            addAction(Actions.REFRESH_STATUS)
            addAction(Actions.CONNECT_REQUEST)
            addAction(Actions.DISCONNECT_REQUEST)
        }
        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val c = context ?: return
                when (intent?.action) {
                    Actions.UI_INIT, Actions.REFRESH_STATUS -> {
                        if (!checkedExisting || !BaseusRfcommController.isTracking()) {
                            discoverConnectedBaseus(c)
                        }
                    }
                    Actions.CONNECT_REQUEST -> {
                        val dev = intent.getParcelableExtra("device", BluetoothDevice::class.java)
                        if (dev != null) {
                            BaseusRfcommController.connectPod(c, dev, prefs)
                        } else {
                            discoverConnectedBaseus(c)
                        }
                    }
                    Actions.DISCONNECT_REQUEST -> {
                        val dev = intent.getParcelableExtra("device", BluetoothDevice::class.java) ?: return
                        BaseusRfcommController.disconnectPod(c, dev)
                    }
                }
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    private fun discoverConnectedBaseus(context: Context) {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        checkedExisting = true
        for (profile in intArrayOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                    runCatching {
                        val target = proxy.connectedDevices.firstOrNull { BaseusEarphones.isBaseusDevice(it) }
                        if (target != null && !BaseusRfcommController.isTracking(target)) {
                            showHeadsetIcon(context)
                            BaseusRfcommController.connectPod(context, target, prefs)
                        }
                    }
                    runCatching { adapter.closeProfileProxy(p, proxy) }
                }
                override fun onServiceDisconnected(p: Int) {}
            }, profile)
        }
    }

    private fun showHeadsetIcon(ctx: Context) {
        if (!ConfigManager.current().forceHeadsetIcon) return
        val sbm = ctx.getSystemService("statusbar") as? StatusBarManager ?: return
        sbm.setIconVisibilityCompat("wireless_headset", true)
    }

    private fun hideHeadsetIcon(ctx: Context) {
        val sbm = ctx.getSystemService("statusbar") as? StatusBarManager ?: return
        ForceStatusBarHeadsetIconGuard.allowModuleHide()
        sbm.setIconVisibilityCompat("wireless_headset", false)
    }
}
