package com.xiaoji.baseuspods.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/** Lightweight HyperOS-style native Android View styling helpers (DayNight aware). */
internal class UiPalette(context: Context) {
    val isDark: Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    val bg: Int = if (isDark) Color.parseColor("#000000") else Color.parseColor("#F5F6FA")
    val card: Int = if (isDark) Color.parseColor("#1C1C1E") else Color.parseColor("#FFFFFF")
    val chipBg: Int = if (isDark) Color.parseColor("#2C2C2E") else Color.parseColor("#EEF1F6")
    val textPrimary: Int = if (isDark) Color.parseColor("#F2F2F7") else Color.parseColor("#18191C")
    val textSecondary: Int = if (isDark) Color.parseColor("#8E8E93") else Color.parseColor("#6E7480")
    val divider: Int = if (isDark) Color.parseColor("#2C2C2E") else Color.parseColor("#ECEEF2")
    val accent: Int = Color.parseColor("#2B7AFB")
    val accentSoft: Int = if (isDark) Color.parseColor("#1D3354") else Color.parseColor("#E6F0FF")
    val green: Int = Color.parseColor("#34C759")
    val orange: Int = Color.parseColor("#FF9500")
}

internal fun Context.dp(value: Int): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

internal fun roundedBg(color: Int, radiusPx: Float): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radiusPx
    setColor(color)
}

internal fun Context.makeSectionTitle(text: String, palette: UiPalette): TextView = TextView(this).apply {
    this.text = text
    setTextColor(palette.textSecondary)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    setPadding(dp(8), dp(14), dp(8), dp(6))
}

internal fun Context.makeCard(palette: UiPalette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = roundedBg(palette.card, dp(20).toFloat())
    setPadding(dp(16), dp(8), dp(16), dp(8))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT,
    )
}

internal fun Context.makeDivider(palette: UiPalette): View = View(this).apply {
    setBackgroundColor(palette.divider)
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
        topMargin = dp(2)
        bottomMargin = dp(2)
    }
}

internal fun Context.makeActionRow(
    title: String,
    subtitle: String? = null,
    valueText: String? = null,
    palette: UiPalette,
    onClick: () -> Unit,
): Pair<LinearLayout, TextView> {
    val valueView = TextView(this).apply {
        text = valueText.orEmpty()
        setTextColor(palette.textSecondary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(8), 0, dp(4), 0)
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(12), 0, dp(12))
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }

        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = title
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            })
            if (!subtitle.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(0, dp(2), 0, 0)
                })
            }
        })
        addView(valueView)
        addView(TextView(context).apply {
            text = "›"
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        })
    }
    return row to valueView
}

internal fun Context.makeSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    palette: UiPalette,
    onToggle: (Boolean) -> Unit,
): Pair<LinearLayout, Switch> {
    val sw = Switch(this).apply {
        isChecked = checked
        setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(10), 0, dp(10))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = title
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            })
            if (!subtitle.isNullOrBlank()) {
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setPadding(0, dp(2), 0, 0)
                })
            }
        })
        addView(sw)
    }
    return row to sw
}
