package com.xiaoji.baseuspods.core

import android.app.Notification
import android.app.NotificationManager
import android.app.StatusBarManager
import android.bluetooth.BluetoothDevice
import android.os.UserHandle
import java.io.BufferedReader
import java.io.InputStreamReader

object SystemApisUtils {
    const val METADATA_IS_UNTETHERED_HEADSET = 6
    const val METADATA_UNTETHERED_LEFT_BATTERY = 10
    const val METADATA_UNTETHERED_RIGHT_BATTERY = 11
    const val METADATA_UNTETHERED_LEFT_CHARGING = 13
    const val METADATA_UNTETHERED_RIGHT_CHARGING = 14
    const val METADATA_DEVICE_TYPE = 17
    const val METADATA_MAIN_BATTERY = 18
    const val METADATA_MAIN_CHARGING = 19

    fun userAll(): UserHandle =
        UserHandle::class.java.getDeclaredField("ALL").apply { isAccessible = true }.get(null) as UserHandle

    fun BluetoothDevice.setMetadataCompat(key: Int, value: ByteArray): Boolean =
        runCatching { invoke(this, "setMetadata", key, value) as? Boolean ?: false }.getOrDefault(false)

    fun NotificationManager.notifyAsUserCompat(tag: String, id: Int, n: Notification, user: UserHandle) {
        invoke(this, "notifyAsUser", tag, id, n, user)
    }

    fun NotificationManager.cancelAsUserCompat(tag: String, id: Int, user: UserHandle) {
        invoke(this, "cancelAsUser", tag, id, user)
    }

    fun StatusBarManager.setIconVisibilityCompat(iconName: String, show: Boolean) {
        invoke(this, "setIconVisibility", iconName, show)
    }

    val isHyperOS: Boolean by lazy {
        runCatching {
            val p = Runtime.getRuntime().exec("getprop ro.mi.os.version.code")
            BufferedReader(InputStreamReader(p.inputStream), 256).use { !it.readLine().isNullOrBlank() }
        }.getOrDefault(false)
    }

    private fun invoke(target: Any, name: String, vararg args: Any?): Any? {
        var cls: Class<*>? = target.javaClass
        while (cls != null) {
            cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == args.size }?.let {
                it.isAccessible = true
                return it.invoke(target, *args)
            }
            cls = cls.superclass
        }
        return null
    }
}
