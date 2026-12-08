package com.xiaoji.baseuspods.hook

import android.content.SharedPreferences
import com.xiaoji.baseuspods.core.ConfigManager
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Method

abstract class HookContext {
    lateinit var module: XposedModule
    lateinit var appClassLoader: ClassLoader
    lateinit var prefs: SharedPreferences
    lateinit var packageName: String

    abstract fun onHook()

    fun refreshConfig() = ConfigManager.refresh(prefs)
    fun fakeDeviceId(): String = ConfigManager.current().fakeDeviceId
    fun fakeSupport(): String = ConfigManager.fakeSupport()

    fun findClass(name: String): Class<*> = Class.forName(name, false, appClassLoader)
    fun findClassOrNull(name: String): Class<*>? = runCatching { findClass(name) }.getOrNull()

    fun findMethod(className: String, methodName: String, vararg paramTypes: Class<*>): Method =
        findClass(className).getDeclaredMethod(methodName, *paramTypes).apply { isAccessible = true }

    fun findMethodByParamCount(className: String, methodName: String, count: Int): Method =
        findClass(className).declaredMethods.first { it.name == methodName && it.parameterTypes.size == count }
            .apply { isAccessible = true }

    fun findConstructor(className: String, vararg paramTypes: Class<*>): Constructor<*> =
        findClass(className).getDeclaredConstructor(*paramTypes).apply { isAccessible = true }

    fun hookBefore(method: Method, block: HookParam.() -> Unit) {
        module.hook(method).intercept { chain ->
            val p = HookParam(chain, null).apply(block)
            if (p.hasResult) p.result else chain.proceed()
        }
    }

    fun hookAfter(method: Method, block: HookParam.() -> Unit) {
        module.hook(method).intercept { chain ->
            val r = chain.proceed()
            HookParam(chain, r).apply(block).result
        }
    }

    fun hookConstructorAfter(ctor: Constructor<*>, block: HookParam.() -> Unit) {
        module.hook(ctor).intercept { chain ->
            chain.proceed().also { HookParam(chain, it).apply(block) }
        }
    }
}

class HookParam(chain: XposedInterface.Chain, initialResult: Any?) {
    val args: List<Any?> = chain.args
    val instance: Any? = chain.thisObject
    var hasResult = false
        private set
    var result: Any? = initialResult
        set(value) {
            hasResult = true
            field = value
        }
}

object HookLog {
    @Volatile
    var module: XposedModule? = null

    fun i(tag: String, msg: String) { module?.log(android.util.Log.INFO, tag, msg) }
    fun d(tag: String, msg: String) { module?.log(android.util.Log.DEBUG, tag, msg) }
    fun w(tag: String, msg: String, t: Throwable? = null) {
        if (t != null) module?.log(android.util.Log.WARN, tag, msg, t)
        else module?.log(android.util.Log.WARN, tag, msg)
    }
    fun e(tag: String, msg: String, t: Throwable? = null) {
        if (t != null) module?.log(android.util.Log.ERROR, tag, msg, t)
        else module?.log(android.util.Log.ERROR, tag, msg)
    }
}

fun getObjectField(instance: Any?, name: String): Any? {
    var cls: Class<*>? = instance?.javaClass ?: return null
    while (cls != null) {
        runCatching { return cls.getDeclaredField(name).apply { isAccessible = true }.get(instance) }
        cls = cls.superclass
    }
    return null
}

fun setObjectField(instance: Any?, name: String, value: Any?) {
    var cls: Class<*>? = instance?.javaClass ?: return
    while (cls != null) {
        runCatching {
            cls.getDeclaredField(name).apply { isAccessible = true }.set(instance, value)
            return
        }
        cls = cls.superclass
    }
}

fun callMethod(instance: Any?, name: String, vararg args: Any?): Any? {
    var cls: Class<*>? = instance?.javaClass ?: return null
    while (cls != null) {
        cls.declaredMethods.firstOrNull { it.name == name && it.parameterTypes.size == args.size }?.let {
            it.isAccessible = true
            return it.invoke(instance, *args)
        }
        cls = cls.superclass
    }
    return null
}
