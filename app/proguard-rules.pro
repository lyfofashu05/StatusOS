-keep class io.github.lyfofashu05.statusos.xposed.IosBarEntry { *; }
-keep class * implements de.robv.android.xposed.IXposedHookLoadPackage { *; }
-keep class io.github.lyfofashu05.statusos.xposed.ModuleStatus { *; }
-keepclassmembers class io.github.lyfofashu05.statusos.xposed.ModuleStatus {
    public static *;
}
-keep class io.github.lyfofashu05.statusos.ui.WifiCallingTileService { *; }
-keep class io.github.lyfofashu05.statusos.ui.WifiCallingStatusReceiver { *; }
-keep class io.github.lyfofashu05.statusos.ui.WifiCallingSettingsProxyActivity { *; }
-dontwarn de.robv.android.xposed.**
