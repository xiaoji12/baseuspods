package com.xiaoji.baseuspods.hook

import android.content.SharedPreferences
import com.xiaoji.baseuspods.core.ConfigManager
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

class HookEntry : XposedModule() {
    private val listeners = mutableListOf<SharedPreferences.OnSharedPreferenceChangeListener>()

    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (!param.isFirstPackage) return
        when (param.packageName) {
            "com.android.bluetooth" -> {
                install(HeadsetStateDispatcher, param)
                install(BluetoothUpstreamHeadsetHook(), param)
                install(ForceStatusBarHeadsetIconGuard, param)
            }
            "com.milink.service" -> install(MiLinkServiceHook, param)
            "com.xiaomi.bluetooth" -> {
                install(MiBluetoothToastHook, param)
                install(BluetoothUpstreamHeadsetHook(), param)
                install(ForceStatusBarHeadsetIconGuard, param)
            }
        }
    }

    private fun install(hook: HookContext, param: PackageLoadedParam) {
        HookLog.module = this
        hook.module = this
        hook.appClassLoader = param.defaultClassLoader
        hook.packageName = param.packageName
        hook.prefs = getRemotePreferences(ConfigManager.PREFS_NAME)
        ConfigManager.refresh(hook.prefs)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, _ ->
            ConfigManager.refresh(sp)
        }
        listeners += listener
        hook.prefs.registerOnSharedPreferenceChangeListener(listener)
        hook.onHook()
    }
}
