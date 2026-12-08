package com.xiaoji.baseuspods.rfcomm

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.ResultReceiver
import com.xiaoji.baseuspods.BuildConfig
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.MiuiStrongToastUtil
import com.xiaoji.baseuspods.core.PodParams
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_DEVICE_TYPE
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_IS_UNTETHERED_HEADSET
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_MAIN_BATTERY
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_MAIN_CHARGING
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_UNTETHERED_LEFT_BATTERY
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_UNTETHERED_LEFT_CHARGING
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_UNTETHERED_RIGHT_BATTERY
import com.xiaoji.baseuspods.core.SystemApisUtils.METADATA_UNTETHERED_RIGHT_CHARGING
import com.xiaoji.baseuspods.core.SystemApisUtils.setMetadataCompat
import com.xiaoji.baseuspods.hook.HookLog
import com.xiaoji.baseuspods.protocol.BaseusPacketFramer
import com.xiaoji.baseuspods.protocol.BaseusPackets
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@SuppressLint("MissingPermission")
object BaseusRfcommController {
    private const val TAG = "Baseuspods-RFCOMM"
    private const val RECONNECT_DELAY_MS = 3000L

    data class StatusSnapshot(
        val address: String? = null,
        val deviceName: String? = null,
        val state: String = "disconnected",
        val battery: BatteryParams? = null,
        val spatialMode: Int = ConfigManager.SPATIAL_NORMAL,
        val eqPreset: Int = 0,
        val dualDevice: Boolean = false,
        val finding: Boolean = false,
    )

    private val writeLock = Any()
    private val ioExecutor = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "BaseusRfcommIO").apply { isDaemon = true }
    }

    @Volatile private var appContext: Context? = null
    @Volatile private var prefs: SharedPreferences? = null
    @Volatile private var currentDevice: BluetoothDevice? = null
    @Volatile private var cachedName: String = "Baseus Bass BC1 Lite"
    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var readerThread: Thread? = null
    @Volatile private var reconnectTask: ScheduledFuture<*>? = null
    @Volatile private var isTracking = false
    @Volatile private var connectionState = "disconnected"

    @Volatile private var currentBattery: BatteryParams? = null
    @Volatile private var currentSpatialMode = ConfigManager.SPATIAL_NORMAL
    @Volatile private var currentEqPreset = 0
    @Volatile private var currentDualDevice = false
    @Volatile private var currentFinding = false
    @Volatile private var islandShownForSession = false
    @Volatile private var popupShownForSession = false
    @Volatile private var receiverRegistered = false

    fun snapshot(): StatusSnapshot = StatusSnapshot(
        address = currentDevice?.address,
        deviceName = runCatching { currentDevice?.alias ?: currentDevice?.name }.getOrNull() ?: cachedName,
        state = connectionState,
        battery = currentBattery,
        spatialMode = currentSpatialMode,
        eqPreset = currentEqPreset,
        dualDevice = currentDualDevice,
        finding = currentFinding,
    )

    fun isTracking(device: BluetoothDevice? = null): Boolean {
        if (!isTracking) return false
        if (device == null) return true
        return currentDevice?.address.equals(device.address, ignoreCase = true)
    }

    fun connectPod(context: Context, device: BluetoothDevice, sharedPrefs: SharedPreferences) {
        appContext = context.applicationContext ?: context
        prefs = sharedPrefs
        ConfigManager.refresh(sharedPrefs)
        registerUiReceiver(appContext!!)

        if (isTracking && currentDevice?.address.equals(device.address, ignoreCase = true) && socket?.isConnected == true) {
            broadcastAllState()
            return
        }

        currentDevice = device
        cachedName = runCatching { device.alias ?: device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: cachedName
        isTracking = true
        islandShownForSession = false
        popupShownForSession = false
        currentFinding = false

        cancelReconnect()
        openSocketAsync(device)
    }

    fun disconnectPod(context: Context, device: BluetoothDevice) {
        if (!currentDevice?.address.equals(device.address, ignoreCase = true)) return
        isTracking = false
        cancelReconnect()
        closeSocket()
        connectionState = "disconnected"
        currentFinding = false
        currentBattery = null
        MiuiStrongToastUtil.sendNotificationCancel(context, device)
        broadcastState("disconnected")
        sendBroadcastToTargets(Actions.PODS_DISCONNECTED) {
            putExtra("address", device.address)
        }
    }

    fun queryStatus(reconnectIfNeeded: Boolean = true) {
        val dev = currentDevice ?: return
        if (socket?.isConnected != true) {
            if (reconnectIfNeeded && isTracking) openSocketAsync(dev)
            return
        }
        ioExecutor.execute {
            sendStatusQueries()
        }
    }

    private fun openSocketAsync(device: BluetoothDevice) {
        ioExecutor.execute {
            if (!isTracking || currentDevice?.address != device.address) return@execute
            closeSocket()
            connectionState = "connecting"
            broadcastState("connecting")
            try {
                val newSocket = device.createRfcommSocketToServiceRecord(BaseusPackets.SPP_UUID)
                newSocket.connect()
                if (!isTracking || currentDevice?.address != device.address) {
                    runCatching { newSocket.close() }
                    return@execute
                }
                socket = newSocket
                connectionState = "connected"
                HookLog.i(TAG, "SPP connected to ${device.address} ($cachedName)")
                broadcastState("connected")
                sendBroadcastToTargets(Actions.PODS_CONNECTED) {
                    putExtra("address", device.address)
                    putExtra("device_name", cachedName)
                }
                startReader(newSocket)

                ioExecutor.schedule({
                    if (socket === newSocket) {
                        writePacket(BaseusPackets.queryAllStatus(), newSocket)
                        ioExecutor.schedule({
                            if (socket === newSocket) sendStatusQueries(newSocket)
                        }, 150, TimeUnit.MILLISECONDS)
                    }
                }, 250, TimeUnit.MILLISECONDS)
            } catch (e: IOException) {
                HookLog.w(TAG, "SPP connect failed: ${e.message}")
                connectionState = "error"
                broadcastState("error")
                scheduleReconnect()
            }
        }
    }

    private fun startReader(activeSocket: BluetoothSocket) {
        val t = Thread({
            val buf = ByteArray(1024)
            val framer = BaseusPacketFramer()
            try {
                val input = activeSocket.inputStream
                while (isTracking && socket === activeSocket) {
                    val n = input.read(buf)
                    if (n > 0) {
                        for (aa in framer.append(buf, n)) {
                            if (socket !== activeSocket) break
                            handleMessage(aa)
                        }
                    } else if (n == -1) {
                        break
                    }
                }
            } catch (_: IOException) {
            } finally {
                if (isTracking && socket === activeSocket) {
                    closeSocket()
                    connectionState = "disconnected"
                    broadcastState("disconnected")
                    scheduleReconnect()
                }
            }
        }, "BaseusRfcommReader").apply { isDaemon = true }
        readerThread = t
        t.start()
    }

    private fun scheduleReconnect() {
        if (!isTracking) return
        val dev = currentDevice ?: return
        cancelReconnect()
        reconnectTask = ioExecutor.schedule({
            if (isTracking && currentDevice?.address == dev.address) {
                openSocketAsync(dev)
            }
        }, RECONNECT_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    private fun cancelReconnect() {
        reconnectTask?.cancel(false)
        reconnectTask = null
    }

    private fun closeSocket() {
        val old = socket
        socket = null
        runCatching { old?.close() }
        readerThread = null
    }

    private fun writePacket(packet: ByteArray, expected: BluetoothSocket? = socket): Boolean {
        val s = expected ?: return false
        if (s !== socket || !s.isConnected) return false
        return synchronized(writeLock) {
            try {
                s.outputStream.write(packet)
                s.outputStream.flush()
                true
            } catch (e: IOException) {
                HookLog.w(TAG, "SPP write failed: ${e.message}")
                false
            }
        }
    }

    private fun sendStatusQueries(target: BluetoothSocket? = socket) {
        val queries = listOf(
            BaseusPackets.queryBudsBattery(),
            BaseusPackets.querySpatialAudio(),
            BaseusPackets.queryEqPreset(),
            BaseusPackets.queryDualDevice(),
        )
        queries.forEachIndexed { idx, pkt ->
            ioExecutor.schedule({ writePacket(pkt, target) }, idx * 90L, TimeUnit.MILLISECONDS)
        }
    }

    private fun handleMessage(aaHex: String) {
        val upper = aaHex.uppercase()
        HookLog.d(TAG, "RX: $upper")

        BaseusPackets.parseBudsBattery(upper)?.let { buds ->
            val left = buds.leftLevel?.let { PodParams(it, buds.leftCharging, true) }
            val right = buds.rightLevel?.let { PodParams(it, buds.rightCharging, true) }
            if (left != null || right != null) {
                onBatteryUpdated(BatteryParams(left = left, right = right))
            }
            return
        }

        BaseusPackets.parseSpatialAudio(upper)?.let { mode ->
            currentSpatialMode = mode
            broadcastSpatial(mode)
            return
        }

        BaseusPackets.parseSettingAck(upper, "AA43")?.let { ok ->
            if (ok) broadcastSpatial(currentSpatialMode)
            return
        }

        BaseusPackets.parseEqPreset(upper)?.let { id ->
            currentEqPreset = id
            broadcastEq(id)
            return
        }

        BaseusPackets.parseSettingAck(upper, "AA31")?.let { ok ->
            if (ok) {
                broadcastEq(currentEqPreset)
            } else {
                ioExecutor.schedule({ writePacket(BaseusPackets.queryEqPreset()) }, 150, TimeUnit.MILLISECONDS)
            }
            return
        }

        BaseusPackets.parseBooleanQuery(upper, "AA96")?.let { enabled ->
            currentDualDevice = enabled
            broadcastDualDevice(enabled)
            return
        }

        BaseusPackets.parseSettingAck(upper, "AA97")?.let { ok ->
            if (ok) broadcastDualDevice(currentDualDevice)
            return
        }

        if (upper.startsWith("AA21") || upper.startsWith("AA22")) {
            sendAppBroadcast(Actions.GESTURE_REPORT) {
                putExtra("address", currentDevice?.address.orEmpty())
                putExtra("baseus_gesture", upper)
            }
            return
        }

        BaseusPackets.parseSettingAck(upper, "AA10")?.let { ok ->
            if (!ok) {
                currentFinding = false
                broadcastFindState(false)
            }
        }
    }

    private fun onBatteryUpdated(battery: BatteryParams) {
        currentBattery = battery
        val ctx = appContext ?: return
        val dev = currentDevice ?: return
        val cfg = prefs?.let { ConfigManager.refresh(it) } ?: ConfigManager.current()

        // Push left/right battery metadata to Android Bluetooth framework
        dev.setMetadataCompat(METADATA_IS_UNTETHERED_HEADSET, "true".toByteArray())
        dev.setMetadataCompat(METADATA_DEVICE_TYPE, "Untethered Headset".toByteArray())
        battery.left?.let {
            dev.setMetadataCompat(METADATA_UNTETHERED_LEFT_BATTERY, it.battery.toString().toByteArray())
            dev.setMetadataCompat(METADATA_UNTETHERED_LEFT_CHARGING, it.isCharging.toString().toByteArray())
        }
        battery.right?.let {
            dev.setMetadataCompat(METADATA_UNTETHERED_RIGHT_BATTERY, it.battery.toString().toByteArray())
            dev.setMetadataCompat(METADATA_UNTETHERED_RIGHT_CHARGING, it.isCharging.toString().toByteArray())
        }
        val mainLevel = listOfNotNull(battery.left, battery.right).minOfOrNull { it.battery }
        if (mainLevel != null) {
            dev.setMetadataCompat(METADATA_MAIN_BATTERY, mainLevel.toString().toByteArray())
            val anyCharging = (battery.left?.isCharging == true) || (battery.right?.isCharging == true)
            dev.setMetadataCompat(METADATA_MAIN_CHARGING, anyCharging.toString().toByteArray())
        }

        sendBroadcastToTargets(Actions.BATTERY_CHANGED) {
            putExtra("address", dev.address)
            putExtra("battery", battery)
            putExtra("left_level", battery.left?.battery ?: -1)
            putExtra("left_charging", battery.left?.isCharging == true)
            putExtra("right_level", battery.right?.battery ?: -1)
            putExtra("right_charging", battery.right?.isCharging == true)
        }

        if (cfg.focusNotification) {
            MiuiStrongToastUtil.sendNotificationUpdate(ctx, battery, dev)
        }
        if (!islandShownForSession && cfg.islandMode != ConfigManager.ISLAND_OFF) {
            islandShownForSession = true
            MiuiStrongToastUtil.sendIslandBroadcast(ctx, battery, dev)
        }
        if (!popupShownForSession && cfg.connectionPopup) {
            popupShownForSession = true
            ctx.sendBroadcast(Intent().apply {
                component = ComponentName(BuildConfig.APPLICATION_ID, "${BuildConfig.APPLICATION_ID}.ui.ConnectionPopupReceiver")
                putExtra("device", dev)
                putExtra("address", dev.address)
                putExtra("device_name", cachedName)
                putExtra("battery", battery)
                putExtra("spatial_mode", currentSpatialMode)
            })
        }
    }

    // --- Commands from UI / MiLink ---

    fun setSpatialMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        currentSpatialMode = clamped
        broadcastSpatial(clamped)
        ioExecutor.execute {
            writePacket(BaseusPackets.setSpatialAudio(clamped))
        }
    }

    fun setEqPreset(presetId: Int) {
        val targetId = presetId.coerceIn(0, 11)
        currentEqPreset = targetId
        broadcastEq(targetId)
        ioExecutor.execute {
            // Baseus Bass BC1 Lite requires Spatial Sound to be Normal (0) before switching EQ
            val hadSpatial = currentSpatialMode != ConfigManager.SPATIAL_NORMAL
            if (hadSpatial) {
                currentSpatialMode = ConfigManager.SPATIAL_NORMAL
                broadcastSpatial(ConfigManager.SPATIAL_NORMAL)
                writePacket(BaseusPackets.setSpatialAudio(ConfigManager.SPATIAL_NORMAL))
                Thread.sleep(180)
            }
            writePacket(BaseusPackets.setEqPreset(targetId))
            ioExecutor.schedule({ writePacket(BaseusPackets.queryEqPreset()) }, 280, TimeUnit.MILLISECONDS)
        }
    }

    fun setDualDevice(enabled: Boolean) {
        currentDualDevice = enabled
        broadcastDualDevice(enabled)
        ioExecutor.execute {
            writePacket(BaseusPackets.setDualDevice(enabled))
        }
    }

    fun setFindEarbuds(ring: Boolean, reply: ResultReceiver? = null) {
        ioExecutor.execute {
            val ok = writePacket(BaseusPackets.setFindEarbuds(ring))
            if (ok) {
                currentFinding = ring
                broadcastFindState(ring)
            }
            reply?.send(if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED, null)
        }
    }

    private fun handleGestureCommand(intent: Intent) {
        val cmd = intent.getStringExtra("command") ?: return
        ioExecutor.execute {
            when (cmd) {
                "query" -> {
                    intArrayOf(0x03, 0x00, 0x02, 0x01).forEachIndexed { i, type ->
                        ioExecutor.schedule({ writePacket(BaseusPackets.queryGesture(type)) }, i * 80L, TimeUnit.MILLISECONDS)
                    }
                }
                "set" -> {
                    val type = intent.getIntExtra("gesture_type", -1)
                    val side = intent.getIntExtra("side", 0) // 1 = left, 2 = right
                    val action = intent.getIntExtra("action", -1)
                    if (type < 0 || action < 0) return@execute
                    val left = if (side == 1) action else null
                    val right = if (side == 2) action else null
                    writePacket(BaseusPackets.setGesture(type, left, right))
                    ioExecutor.schedule({ writePacket(BaseusPackets.queryGesture(type)) }, 200, TimeUnit.MILLISECONDS)
                }
            }
        }
    }

    // --- Broadcast Helpers ---

    private fun registerUiReceiver(context: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Actions.UI_INIT)
            addAction(Actions.REFRESH_STATUS)
            addAction(Actions.SPATIAL_SET)
            addAction(Actions.EQ_SET)
            addAction(Actions.DUAL_DEVICE_SET)
            addAction(Actions.GESTURE_CMD)
            addAction(Actions.FIND_SET)
            addAction(Actions.CONFIG_CHANGED)
        }
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Actions.UI_INIT -> broadcastAllState()
                    Actions.REFRESH_STATUS -> {
                        broadcastAllState()
                        queryStatus(reconnectIfNeeded = true)
                    }
                    Actions.SPATIAL_SET -> setSpatialMode(intent.getIntExtra("mode", 0))
                    Actions.EQ_SET -> setEqPreset(intent.getIntExtra("preset", 0))
                    Actions.DUAL_DEVICE_SET -> setDualDevice(intent.getBooleanExtra("enabled", false))
                    Actions.GESTURE_CMD -> handleGestureCommand(intent)
                    Actions.FIND_SET -> {
                        val ring = intent.getBooleanExtra("ring", false)
                        val reply = intent.getParcelableExtra(Actions.EXTRA_RESULT_RECEIVER, ResultReceiver::class.java)
                        setFindEarbuds(ring, reply)
                    }
                    Actions.CONFIG_CHANGED -> prefs?.let { ConfigManager.refresh(it) }
                }
            }
        }, filter, Context.RECEIVER_EXPORTED)
        receiverRegistered = true
    }

    private fun broadcastAllState() {
        val dev = currentDevice
        broadcastState(connectionState)
        if (dev != null && connectionState == "connected") {
            sendBroadcastToTargets(Actions.PODS_CONNECTED) {
                putExtra("address", dev.address)
                putExtra("device_name", cachedName)
            }
        }
        currentBattery?.let { b ->
            sendBroadcastToTargets(Actions.BATTERY_CHANGED) {
                putExtra("address", dev?.address.orEmpty())
                putExtra("battery", b)
                putExtra("left_level", b.left?.battery ?: -1)
                putExtra("left_charging", b.left?.isCharging == true)
                putExtra("right_level", b.right?.battery ?: -1)
                putExtra("right_charging", b.right?.isCharging == true)
            }
        }
        broadcastSpatial(currentSpatialMode)
        broadcastEq(currentEqPreset)
        broadcastDualDevice(currentDualDevice)
        broadcastFindState(currentFinding)
    }

    private fun broadcastState(state: String) {
        sendAppBroadcast(Actions.STATE_CHANGED) {
            putExtra("state", state)
            putExtra("address", currentDevice?.address.orEmpty())
            putExtra("device_name", cachedName)
        }
    }

    private fun broadcastSpatial(mode: Int) {
        sendBroadcastToTargets(Actions.SPATIAL_CHANGED) {
            putExtra("address", currentDevice?.address.orEmpty())
            putExtra("mode", mode)
        }
    }

    private fun broadcastEq(presetId: Int) {
        sendAppBroadcast(Actions.EQ_CHANGED) {
            putExtra("preset", presetId)
        }
    }

    private fun broadcastDualDevice(enabled: Boolean) {
        sendAppBroadcast(Actions.DUAL_DEVICE_CHANGED) {
            putExtra("enabled", enabled)
        }
    }

    private fun broadcastFindState(ringing: Boolean) {
        sendBroadcastToTargets(Actions.FIND_STATE_CHANGED) {
            putExtra("address", currentDevice?.address.orEmpty())
            putExtra("ringing", ringing)
        }
    }

    private fun sendAppBroadcast(action: String, fill: Intent.() -> Unit) {
        val ctx = appContext ?: return
        ctx.sendBroadcast(Intent(action).apply {
            setPackage(BuildConfig.APPLICATION_ID)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            fill()
        })
    }

    private fun sendBroadcastToTargets(action: String, fill: Intent.() -> Unit) {
        val ctx = appContext ?: return
        listOf(BuildConfig.APPLICATION_ID, "com.milink.service", "com.xiaomi.bluetooth").forEach { pkg ->
            ctx.sendBroadcast(Intent(action).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                fill()
            })
        }
    }

    /** Formats battery status payload for HyperOS IMiuiHeadsetCallback.refreshStatus(). */
    fun miuiRefreshPayload(battery: BatteryParams?): String {
        val l = battery?.left?.takeIf { it.isConnected }?.battery ?: 0
        val r = battery?.right?.takeIf { it.isConnected }?.battery ?: 0
        val lc = if (battery?.left?.isCharging == true) 1 else 0
        val rc = if (battery?.right?.isCharging == true) 1 else 0
        return "0102,$l,$r,0,$lc,$rc,0"
    }
}
