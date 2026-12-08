package com.xiaoji.baseuspods.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.xiaoji.baseuspods.R
import com.xiaoji.baseuspods.core.Actions
import com.xiaoji.baseuspods.core.ArtworkSlot
import com.xiaoji.baseuspods.core.BatteryParams
import com.xiaoji.baseuspods.core.ConfigManager
import com.xiaoji.baseuspods.core.PodImageStore

class PopupActivity : Activity() {
    private lateinit var palette: UiPalette
    private var battery: BatteryParams? = null
    private var spatialMode = ConfigManager.SPATIAL_NORMAL
    private var deviceAddress = ""
    private var deviceName = ""

    private lateinit var leftText: TextView
    private lateinit var rightText: TextView
    private val spatialButtons = mutableListOf<TextView>()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Actions.BATTERY_CHANGED -> {
                    battery = intent.getParcelableExtra("battery", BatteryParams::class.java)
                    updateBattery()
                }
                Actions.SPATIAL_CHANGED -> {
                    spatialMode = intent.getIntExtra("mode", 0).coerceIn(0, 2)
                    updateSpatialButtons()
                }
                Actions.PODS_DISCONNECTED -> finish()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = UiPalette(this)
        val prefs = getSharedPreferences(ConfigManager.PREFS_NAME, MODE_PRIVATE)

        deviceAddress = intent.getStringExtra("address").orEmpty()
        deviceName = intent.getStringExtra("device_name")?.takeIf { it.isNotBlank() }
            ?: getString(R.string.default_device_name)
        battery = intent.getParcelableExtra("battery", BatteryParams::class.java)
        spatialMode = intent.getIntExtra("spatial_mode", ConfigManager.SPATIAL_NORMAL).coerceIn(0, 2)

        val backdrop = FrameLayout(this).apply {
            setOnClickListener { finish() }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.card, dp(26).toFloat())
            setPadding(dp(20), dp(20), dp(20), dp(18))
            isClickable = true
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ).apply {
                setMargins(dp(14), dp(14), dp(14), dp(28))
            }

            addView(TextView(context).apply {
                text = deviceName
                gravity = Gravity.CENTER
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })

            addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                PodImageStore.loadLocalBitmap(context, prefs, ArtworkSlot.BOX)?.let { setImageBitmap(it) }
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(136)).apply {
                    topMargin = dp(10)
                }
            })

            // Left / Right battery row
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(14))

                leftText = TextView(context).apply {
                    gravity = Gravity.CENTER
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = roundedBg(palette.chipBg, dp(12).toFloat())
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                rightText = TextView(context).apply {
                    gravity = Gravity.CENTER
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = roundedBg(palette.chipBg, dp(12).toFloat())
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(10)
                    }
                }
                addView(leftText)
                addView(rightText)
            })

            // Spatial sound quick 3-mode selector
            addView(TextView(context).apply {
                text = getString(R.string.spatial_sound)
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(2), 0, 0, dp(6))
            })
            val segRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 0, 0, dp(14))
            }
            listOf(
                ConfigManager.SPATIAL_NORMAL to getString(R.string.spatial_normal),
                ConfigManager.SPATIAL_MUSIC to getString(R.string.spatial_music),
                ConfigManager.SPATIAL_CINEMA to getString(R.string.spatial_cinema),
            ).forEachIndexed { idx, (modeVal, label) ->
                val btn = TextView(context).apply {
                    text = label
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply {
                        if (idx > 0) marginStart = dp(8)
                    }
                    setOnClickListener {
                        spatialMode = modeVal
                        updateSpatialButtons()
                        sendBroadcast(Intent(Actions.SPATIAL_SET).apply {
                            setPackage("com.android.bluetooth")
                            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                            if (deviceAddress.isNotBlank()) putExtra("address", deviceAddress)
                            putExtra("mode", modeVal)
                        })
                    }
                }
                spatialButtons += btn
                segRow.addView(btn)
            }
            addView(segRow)

            // Bottom buttons
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(TextView(context).apply {
                    text = getString(R.string.action_more)
                    gravity = Gravity.CENTER
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    background = roundedBg(palette.chipBg, dp(14).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
                    setOnClickListener {
                        startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                })
                addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(dp(10), 1) })
                addView(TextView(context).apply {
                    text = getString(R.string.action_close)
                    gravity = Gravity.CENTER
                    setTextColor(0xFFFFFFFF.toInt())
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                    background = roundedBg(palette.accent, dp(14).toFloat())
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f)
                    setOnClickListener { finish() }
                })
            })
        }
        backdrop.addView(card)
        setContentView(backdrop)

        registerReceiver(receiver, IntentFilter().apply {
            addAction(Actions.BATTERY_CHANGED)
            addAction(Actions.SPATIAL_CHANGED)
            addAction(Actions.PODS_DISCONNECTED)
        }, RECEIVER_EXPORTED)

        updateBattery()
        updateSpatialButtons()
        sendBroadcast(Intent(Actions.UI_INIT).apply {
            setPackage("com.android.bluetooth")
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        })
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(receiver) }
        super.onDestroy()
    }

    private fun updateBattery() {
        val l = battery?.left?.takeIf { it.isConnected }
        val r = battery?.right?.takeIf { it.isConnected }
        leftText.text = if (l != null) "${getString(R.string.left_ear)} ${l.battery}%${if (l.isCharging) " ⚡" else ""}"
        else "${getString(R.string.left_ear)} --"
        rightText.text = if (r != null) "${getString(R.string.right_ear)} ${r.battery}%${if (r.isCharging) " ⚡" else ""}"
        else "${getString(R.string.right_ear)} --"
    }

    private fun updateSpatialButtons() {
        spatialButtons.forEachIndexed { idx, btn ->
            val selected = idx == spatialMode
            btn.background = roundedBg(if (selected) palette.accent else palette.chipBg, dp(12).toFloat())
            btn.setTextColor(if (selected) 0xFFFFFFFF.toInt() else palette.textPrimary)
            btn.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }
}
