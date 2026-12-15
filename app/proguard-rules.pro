-keep class io.github.xkkabishou.vtios.xposed.IosBarEntry { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class io.github.xkkabishou.vtios.xposed.ModuleStatus { *; }
-keepclassmembers class io.github.xkkabishou.vtios.xposed.ModuleStatus {
    public static *;
}
-keep class io.github.xkkabishou.vtios.ui.WifiCallingTileService { *; }
-keep class io.github.xkkabishou.vtios.ui.WifiCallingStatusReceiver { *; }
-keep class io.github.xkkabishou.vtios.ui.WifiCallingSettingsProxyActivity { *; }
-dontwarn de.robv.android.xposed.**
