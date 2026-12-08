package com.xiaoji.baseuspods.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.xiaoji.baseuspods.BuildConfig
import com.xiaoji.baseuspods.R
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.ArtworkSlot
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.PodImageStore
import com.xiaoji.baseuspods.protocol.BaseusEqPresets
import com.xiaoji.baseuspods.protocol.BaseusPackets
import io.github.libxposed.service.XposedService

class MainActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var palette: UiPalette

    private var connected = false
    private var deviceAddress = ""
    private var deviceName = ""
    private var battery: BatteryParams? = null
    private var spatialMode = ConfigManager.SPATIAL_NORMAL
    private var eqPresetId = 0
    private var dualDevice = false
    private var finding = false
    private var leftGestures = mutableMapOf<Int, Int>()
    private var rightGestures = mutableMapOf<Int, Int>()
    private var pendingPickSlot: ArtworkSlot? = null
    private var suppressSwitchCallbacks = false
    private var gestureRefreshCallback: (() -> Unit)? = null

    // Dynamic UI references
    private lateinit var titleText: TextView
    private lateinit var statusPill: TextView
    private lateinit var xposedBadge: TextView
    private lateinit var heroImage: ImageView
    private lateinit var leftIconView: ImageView
    private lateinit var rightIconView: ImageView
    private lateinit var leftBattText: TextView
    private lateinit var rightBattText: TextView
    private val spatialButtons = mutableListOf<TextView>()
    private lateinit var eqValueText: TextView
    private lateinit var dualSwitch: Switch
    private lateinit var findValueText: TextView
    private lateinit var islandValueText: TextView

    private val xposedListener: (XposedService?) -> Unit = { svc ->
        runOnUiThread { updateXposedBadge(svc != null) }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Actions.STATE_CHANGED -> {
                    val state = intent.getStringExtra("state") ?: "disconnected"
                    connected = state == "connected"
                    intent.getStringExtra("address")?.takeIf { it.isNotBlank() }?.let { deviceAddress = it }
                    intent.getStringExtra("device_name")?.takeIf { it.isNotBlank() }?.let { deviceName = it }
                    updateStatusViews(state)
                }
                Actions.PODS_CONNECTED -> {
                    connected = true
                    intent.getStringExtra("address")?.takeIf { it.isNotBlank() }?.let { deviceAddress = it }
                    intent.getStringExtra("device_name")?.takeIf { it.isNotBlank() }?.let { deviceName = it }
                    updateStatusViews("connected")
                }
                Actions.PODS_DISCONNECTED -> {
                    connected = false
                    battery = null
                    finding = false
                    updateStatusViews("disconnected")
                    updateBatteryViews()
                    updateFindView()
                }
                Actions.BATTERY_CHANGED -> {
                    battery = intent.getParcelableExtra("battery", BatteryParams::class.java)
                    updateBatteryViews()
                }
                Actions.SPATIAL_CHANGED -> {
                    spatialMode = intent.getIntExtra("mode", 0).coerceIn(0, 2)
                    updateSpatialButtons()
                }
                Actions.EQ_CHANGED -> {
                    eqPresetId = intent.getIntExtra("preset", 0).coerceIn(0, 11)
                    updateEqView()
                }
                Actions.DUAL_DEVICE_CHANGED -> {
                    dualDevice = intent.getBooleanExtra("enabled", false)
                    suppressSwitchCallbacks = true
                    dualSwitch.isChecked = dualDevice
                    suppressSwitchCallbacks = false
                }
                Actions.FIND_STATE_CHANGED -> {
                    finding = intent.getBooleanExtra("ringing", false)
                    updateFindView()
                }
                Actions.GESTURE_REPORT -> {
                    val raw = intent.getStringExtra("baseus_gesture") ?: return
                    BaseusPackets.parseGesture(raw)?.let { g ->
                        leftGestures[g.gestureType] = g.leftAction
                        rightGestures[g.gestureType] = g.rightAction
                        gestureRefreshCallback?.invoke()
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)
        ConfigManager.refresh(prefs)
        palette = UiPalette(this)
        deviceName = getString(R.string.default_device_name)

        window.decorView.systemUiVisibility = if (palette.isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        setContentView(buildContentView())

        registerReceiver(receiver, IntentFilter().apply {
            addAction(Actions.STATE_CHANGED)
            addAction(Actions.PODS_CONNECTED)
            addAction(Actions.PODS_DISCONNECTED)
            addAction(Actions.BATTERY_CHANGED)
            addAction(Actions.SPATIAL_CHANGED)
            addAction(Actions.EQ_CHANGED)
            addAction(Actions.DUAL_DEVICE_CHANGED)
            addAction(Actions.FIND_STATE_CHANGED)
            addAction(Actions.GESTURE_REPORT)
        }, RECEIVER_EXPORTED)

        BaseusApp.addServiceListener(xposedListener)
        reloadArtworkViews()
        updateStatusViews("disconnected")
        updateBatteryViews()
        updateSpatialButtons()
        updateEqView()
        updateFindView()
    }

    override fun onResume() {
        super.onResume()
        sendBtBroadcast(Actions.UI_INIT)
        sendBtBroadcast(Actions.REFRESH_STATUS)
    }

    override fun onDestroy() {
        BaseusApp.removeServiceListener(xposedListener)
        runCatching { unregisterReceiver(receiver) }
        super.onDestroy()
    }

    private fun buildContentView(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(28))
            setOnApplyWindowInsetsListener { v, insets ->
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(dp(16), sys.top + dp(10), dp(16), sys.bottom + dp(24))
                insets
            }
        }

        // Top Bar
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(12))

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                titleText = TextView(context).apply {
                    text = deviceName
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                }
                addView(titleText)
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, 0)
                    statusPill = TextView(context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                    }
                    xposedBadge = TextView(context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setPadding(dp(8), dp(2), dp(8), dp(2))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { marginStart = dp(6) }
                    }
                    addView(statusPill)
                    addView(xposedBadge)
                })
            })

            addView(TextView(context).apply {
                text = getString(R.string.action_connect)
                setTextColor(palette.accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = roundedBg(palette.accentSoft, dp(16).toFloat())
                setPadding(dp(14), dp(7), dp(14), dp(7))
                setOnClickListener {
                    sendBtBroadcast(Actions.CONNECT_REQUEST)
                    sendBtBroadcast(Actions.REFRESH_STATUS)
                }
            })
        })

        // Hero Earbuds + L/R Battery Card (no case battery)
        root.addView(makeCard(palette).apply {
            setPadding(dp(16), dp(16), dp(16), dp(16))
            heroImage = ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(156))
            }
            addView(heroImage)

            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)

                val (leftView, lImg, lTxt) = makeBudBatteryPill(getString(R.string.left_ear))
                val (rightView, rImg, rTxt) = makeBudBatteryPill(getString(R.string.right_ear))
                leftIconView = lImg
                rightIconView = rImg
                leftBattText = lTxt
                rightBattText = rTxt
                addView(leftView)
                addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(12), 1) })
                addView(rightView)
            })
        })

        // Section: 音效控制
        root.addView(makeSectionTitle(getString(R.string.section_audio_control), palette))
        root.addView(makeCard(palette).apply {
            // 空间音效 3-mode segmented control
            addView(TextView(context).apply {
                text = getString(R.string.spatial_sound)
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setPadding(0, dp(10), 0, dp(10))
            })
            val segRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(10))
            }
            spatialButtons.clear()
            val modes = listOf(
                ConfigManager.SPATIAL_NORMAL to getString(R.string.spatial_normal),
                ConfigManager.SPATIAL_MUSIC to getString(R.string.spatial_music),
                ConfigManager.SPATIAL_CINEMA to getString(R.string.spatial_cinema),
            )
            modes.forEachIndexed { idx, (modeValue, label) ->
                val btn = TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                        if (idx > 0) marginStart = dp(8)
                    }
                    setOnClickListener {
                        if (!ensureConnected()) return@setOnClickListener
                        spatialMode = modeValue
                        updateSpatialButtons()
                        sendBtBroadcast(Actions.SPATIAL_SET) { putExtra("mode", modeValue) }
                    }
                }
                spatialButtons += btn
                segRow.addView(btn)
            }
            addView(segRow)
            addView(makeDivider(palette))

            // EQ 模式
            val (eqRow, eqVal) = makeActionRow(
                title = getString(R.string.eq_mode),
                palette = palette,
                onClick = { if (ensureConnected()) showEqDialog() },
            )
            eqValueText = eqVal
            addView(eqRow)
        })

        // Section: 其他
        root.addView(makeSectionTitle(getString(R.string.section_other), palette))
        root.addView(makeCard(palette).apply {
            val (dualRow, sw) = makeSwitchRow(
                title = getString(R.string.dual_device),
                subtitle = getString(R.string.dual_device_summary),
                checked = dualDevice,
                palette = palette,
                onToggle = { enabled ->
                    if (suppressSwitchCallbacks) return@makeSwitchRow
                    if (!ensureConnected()) {
                        suppressSwitchCallbacks = true
                        dualSwitch.isChecked = dualDevice
                        suppressSwitchCallbacks = false
                        return@makeSwitchRow
                    }
                    dualDevice = enabled
                    sendBtBroadcast(Actions.DUAL_DEVICE_SET) { putExtra("enabled", enabled) }
                },
            )
            dualSwitch = sw
            addView(dualRow)
            addView(makeDivider(palette))

            val (gestureRow, _) = makeActionRow(
                title = getString(R.string.gesture_settings),
                palette = palette,
                onClick = { if (ensureConnected()) showGestureDialog() },
            )
            addView(gestureRow)
            addView(makeDivider(palette))

            val (findRow, fVal) = makeActionRow(
                title = getString(R.string.find_earbuds),
                palette = palette,
                onClick = { if (ensureConnected()) toggleFindEarbuds() },
            )
            findValueText = fVal
            addView(findRow)
            addView(makeDivider(palette))

            val (artRow, _) = makeActionRow(
                title = getString(R.string.custom_artwork),
                palette = palette,
                onClick = { showArtworkDialog() },
            )
            addView(artRow)
        })

        // Section: 小米系统集成
        val cfg = ConfigManager.current()
        root.addView(makeSectionTitle(getString(R.string.section_module), palette))
        root.addView(makeCard(palette).apply {
            val (focusRow, _) = makeSwitchRow(
                title = getString(R.string.setting_focus_notification),
                checked = cfg.focusNotification,
                palette = palette,
                onToggle = { saveConfig(ConfigManager.current().copy(focusNotification = it)) },
            )
            addView(focusRow)
            addView(makeDivider(palette))

            val (popupRow, _) = makeSwitchRow(
                title = getString(R.string.setting_connection_popup),
                checked = cfg.connectionPopup,
                palette = palette,
                onToggle = { saveConfig(ConfigManager.current().copy(connectionPopup = it)) },
            )
            addView(popupRow)
            addView(makeDivider(palette))

            val (islandRow, iVal) = makeActionRow(
                title = getString(R.string.setting_island_mode),
                valueText = islandLabel(cfg.islandMode),
                palette = palette,
                onClick = { showIslandModeDialog() },
            )
            islandValueText = iVal
            addView(islandRow)
            addView(makeDivider(palette))

            val (iconRow, _) = makeSwitchRow(
                title = getString(R.string.setting_force_icon),
                checked = cfg.forceHeadsetIcon,
                palette = palette,
                onToggle = { saveConfig(ConfigManager.current().copy(forceHeadsetIcon = it)) },
            )
            addView(iconRow)
        })

        // Version footer
        root.addView(TextView(this).apply {
            text = "${getString(R.string.app_name)} v${BuildConfig.VERSION_NAME} · ${BuildConfig.APPLICATION_ID}"
            gravity = Gravity.CENTER
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(18), 0, dp(6))
        })

        scroll.addView(root)
        return scroll
    }

    private fun makeBudBatteryPill(label: String): Triple<LinearLayout, ImageView, TextView> {
        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        }
        val txt = TextView(this).apply {
            text = "$label --"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(dp(8), 0, 0, 0)
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = roundedBg(palette.chipBg, dp(14).toFloat())
            setPadding(dp(12), dp(8), dp(14), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(img)
            addView(txt)
        }
        return Triple(box, img, txt)
    }

    private fun reloadArtworkViews() {
        PodImageStore.loadLocalBitmap(this, prefs, ArtworkSlot.BOX)?.let { heroImage.setImageBitmap(it) }
        PodImageStore.loadLocalBitmap(this, prefs, ArtworkSlot.LEFT)?.let { leftIconView.setImageBitmap(it) }
        PodImageStore.loadLocalBitmap(this, prefs, ArtworkSlot.RIGHT)?.let { rightIconView.setImageBitmap(it) }
    }

    private fun updateStatusViews(state: String) {
        titleText.text = deviceName
        val (textRes, color) = when (state) {
            "connected" -> R.string.status_connected to palette.green
            "connecting" -> R.string.status_connecting to palette.orange
            else -> R.string.status_disconnected to palette.textSecondary
        }
        statusPill.text = getString(textRes)
        statusPill.setTextColor(color)
        statusPill.background = roundedBg(palette.chipBg, dp(10).toFloat())
    }

    private fun updateXposedBadge(active: Boolean) {
        xposedBadge.text = getString(if (active) R.string.status_module_active else R.string.status_module_inactive)
        xposedBadge.setTextColor(if (active) palette.accent else palette.orange)
        xposedBadge.background = roundedBg(palette.chipBg, dp(10).toFloat())
    }

    private fun updateBatteryViews() {
        val l = battery?.left?.takeIf { it.isConnected }
        val r = battery?.right?.takeIf { it.isConnected }
        leftBattText.text = if (l != null) "${getString(R.string.left_ear)} ${l.battery}%${if (l.isCharging) " ⚡" else ""}"
        else "${getString(R.string.left_ear)} --"
        rightBattText.text = if (r != null) "${getString(R.string.right_ear)} ${r.battery}%${if (r.isCharging) " ⚡" else ""}"
        else "${getString(R.string.right_ear)} --"
    }

    private fun updateSpatialButtons() {
        spatialButtons.forEachIndexed { idx, btn ->
            val selected = idx == spatialMode
            btn.background = roundedBg(if (selected) palette.accent else palette.chipBg, dp(14).toFloat())
            btn.setTextColor(if (selected) 0xFFFFFFFF.toInt() else palette.textPrimary)
            btn.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun updateEqView() {
        val preset = BaseusEqPresets.byId(eqPresetId) ?: BaseusEqPresets.ALL.first()
        eqValueText.text = preset.displayName()
    }

    private fun updateFindView() {
        findValueText.text = getString(if (finding) R.string.find_stop else R.string.find_play)
        findValueText.setTextColor(if (finding) palette.orange else palette.textSecondary)
    }

    private fun showEqDialog() {
        val names = BaseusEqPresets.ALL.map { it.displayName() }.toTypedArray()
        val currentIdx = BaseusEqPresets.ALL.indexOfFirst { it.id == eqPresetId }.coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.eq_mode)
            .setSingleChoiceItems(names, currentIdx) { dialog, which ->
                val chosen = BaseusEqPresets.ALL[which]
                eqPresetId = chosen.id
                updateEqView()
                sendBtBroadcast(Actions.EQ_SET) { putExtra("preset", chosen.id) }
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showGestureDialog() {
        sendBtBroadcast(Actions.GESTURE_CMD) { putExtra("command", "query") }
        var side = 1 // 1=left, 2=right
        val slots = listOf(
            0x03 to getString(R.string.gesture_single),
            0x00 to getString(R.string.gesture_double),
            0x02 to getString(R.string.gesture_triple),
            0x01 to getString(R.string.gesture_hold),
        )
        val actions = listOf(
            0x00 to getString(R.string.gesture_none),
            0x01 to getString(R.string.gesture_play_pause),
            0x02 to getString(R.string.gesture_prev),
            0x03 to getString(R.string.gesture_next),
            0x04 to getString(R.string.gesture_voice),
            0x0B to getString(R.string.gesture_vol_up),
            0x0C to getString(R.string.gesture_vol_down),
        )

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(8))
        }
        val tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(12))
        }
        val leftTab = TextView(this).apply {
            text = getString(R.string.gesture_left)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
        }
        val rightTab = TextView(this).apply {
            text = getString(R.string.gesture_right)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(8) }
        }
        tabRow.addView(leftTab)
        tabRow.addView(rightTab)
        container.addView(tabRow)

        val valueViews = mutableMapOf<Int, TextView>()
        fun actionLabel(code: Int): String = actions.firstOrNull { it.first == code }?.second ?: actions.first().second

        fun refresh() {
            leftTab.background = roundedBg(if (side == 1) palette.accent else palette.chipBg, dp(12).toFloat())
            leftTab.setTextColor(if (side == 1) 0xFFFFFFFF.toInt() else palette.textPrimary)
            rightTab.background = roundedBg(if (side == 2) palette.accent else palette.chipBg, dp(12).toFloat())
            rightTab.setTextColor(if (side == 2) 0xFFFFFFFF.toInt() else palette.textPrimary)
            val map = if (side == 1) leftGestures else rightGestures
            slots.forEach { (type, _) ->
                valueViews[type]?.text = actionLabel(map[type] ?: 0x00)
            }
        }

        leftTab.setOnClickListener { side = 1; refresh() }
        rightTab.setOnClickListener { side = 2; refresh() }

        slots.forEachIndexed { idx, (type, title) ->
            if (idx > 0) container.addView(makeDivider(palette))
            val (row, valView) = makeActionRow(title = title, palette = palette) {
                val map = if (side == 1) leftGestures else rightGestures
                val cur = actions.indexOfFirst { it.first == (map[type] ?: 0x00) }.coerceAtLeast(0)
                AlertDialog.Builder(this)
                    .setTitle(title)
                    .setSingleChoiceItems(actions.map { it.second }.toTypedArray(), cur) { d, which ->
                        val chosen = actions[which].first
                        map[type] = chosen
                        refresh()
                        sendBtBroadcast(Actions.GESTURE_CMD) {
                            putExtra("command", "set")
                            putExtra("gesture_type", type)
                            putExtra("side", side)
                            putExtra("action", chosen)
                        }
                        d.dismiss()
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            valueViews[type] = valView
            container.addView(row)
        }

        gestureRefreshCallback = { refresh() }
        refresh()
        AlertDialog.Builder(this)
            .setTitle(R.string.gesture_settings)
            .setView(container)
            .setPositiveButton(R.string.action_close, null)
            .setOnDismissListener { gestureRefreshCallback = null }
            .show()
    }

    private fun toggleFindEarbuds() {
        if (finding) {
            finding = false
            updateFindView()
            sendBtBroadcast(Actions.FIND_SET) { putExtra("ring", false) }
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.find_earbuds)
            .setMessage(R.string.find_warning)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.confirm) { _, _ ->
                finding = true
                updateFindView()
                sendBtBroadcast(Actions.FIND_SET) { putExtra("ring", true) }
            }
            .show()
    }

    private fun showArtworkDialog() {
        val items = arrayOf(
            getString(R.string.artwork_box),
            getString(R.string.artwork_left),
            getString(R.string.artwork_right),
            getString(R.string.artwork_reset),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.custom_artwork)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> pickImage(ArtworkSlot.BOX)
                    1 -> pickImage(ArtworkSlot.LEFT)
                    2 -> pickImage(ArtworkSlot.RIGHT)
                    3 -> {
                        PodImageStore.resetAll(this, prefs)
                        BaseusApp.notifyConfigChanged(application)
                        reloadArtworkViews()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun pickImage(slot: ArtworkSlot) {
        pendingPickSlot = slot
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQ_PICK_IMAGE)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_IMAGE && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            val slot = pendingPickSlot ?: return
            if (PodImageStore.saveCustomImage(this, prefs, slot, uri)) {
                BaseusApp.notifyConfigChanged(application)
                reloadArtworkViews()
            }
        }
    }

    private fun showIslandModeDialog() {
        val labels = arrayOf(
            getString(R.string.island_off),
            getString(R.string.island_module),
            getString(R.string.island_official),
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.setting_island_mode)
            .setSingleChoiceItems(labels, ConfigManager.current().islandMode) { d, which ->
                saveConfig(ConfigManager.current().copy(islandMode = which))
                islandValueText.text = islandLabel(which)
                d.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun islandLabel(mode: Int): String = when (mode) {
        ConfigManager.ISLAND_OFF -> getString(R.string.island_off)
        ConfigManager.ISLAND_OFFICIAL -> getString(R.string.island_official)
        else -> getString(R.string.island_module)
    }

    private fun saveConfig(cfg: com.xiaoji.baseuspods.core.ModuleConfig) {
        ConfigManager.save(prefs, cfg)
        BaseusApp.notifyConfigChanged(application)
    }

    private fun ensureConnected(): Boolean {
        if (connected) return true
        Toast.makeText(this, R.string.status_disconnected, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun sendBtBroadcast(action: String, fill: Intent.() -> Unit = {}) {
        sendBroadcast(Intent(action).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            if (deviceAddress.isNotBlank()) putExtra("address", deviceAddress)
            fill()
        })
    }

    companion object {
        private const val REQ_PICK_IMAGE = 1001
    }
}
