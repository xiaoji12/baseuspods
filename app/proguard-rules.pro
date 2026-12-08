# Kotlin intrinsics stripping
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void check*(...);
    public static void throw*(...);
}

-repackageclasses
-allowaccessmodification
-overloadaggressively
-renamesourcefileattribute SourceFile
-keepattributes *Annotation*

# Keep Xposed entry point and hook classes
-keep class com.xiaoji.baseuspods.hook.HookEntry { *; }
-keep class com.xiaoji.baseuspods.hook.** { *; }

# Keep Parcelable classes used across process boundaries
-keep class com.xiaoji.baseuspods.core.BatteryParams { *; }
-keep class com.xiaoji.baseuspods.core.PodParams { *; }
