package com.xiaoji.baseuspods.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice

object BaseusEarphones {
    private val KEYWORDS = arrayOf("baseus", "bc1", "bass bc", "bowie ")

    fun isBaseusName(name: String?): Boolean {
        val lower = name?.trim()?.lowercase() ?: return false
        return KEYWORDS.any { lower.contains(it) }
    }

    @SuppressLint("MissingPermission")
    fun isBaseusDevice(device: BluetoothDevice?): Boolean {
        if (device == null) return false
        val name = runCatching { device.name ?: device.alias }.getOrNull()
        return isBaseusName(name)
    }
}
