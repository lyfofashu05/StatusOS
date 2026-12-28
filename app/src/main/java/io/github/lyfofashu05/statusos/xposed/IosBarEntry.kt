package io.github.lyfofashu05.statusos.xposed

import android.content.pm.ApplicationInfo
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.config.CornerScope
import io.github.lyfofashu05.statusos.config.HookConfig
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.xposed.brightness.VideoBrightnessHook
import io.github.lyfofashu05.statusos.xposed.surface.CornerHook

class IosBarEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // 系统框架只处理亮度。不能把外观、插件或桌面代码带入显示服务。
        if (lpparam.packageName == "android") {
            if (lpparam.processName == "android" || lpparam.processName == "system_server") {
                VideoBrightnessHook.install(lpparam.classLoader)
            }
            return
        }
        if (lpparam.processName != lpparam.packageName) return
        when (lpparam.packageName) {
            IosBarConfig.MODULE_PACKAGE -> hookSelf(lpparam.classLoader)
            IosBarConfig.SYSTEMUI_PACKAGE -> {
                val config = HookConfig()
                SystemUiIosBarHook.install(lpparam.classLoader, config)
                val options = config.surfaceOptions()
                SystemSurfaceHook.install(lpparam.classLoader, options)
                if (options.unifiedCorners) CornerHook.onStartup(lpparam.packageName, lpparam.classLoader)
            }
            else -> {
                val flags = lpparam.appInfo?.flags ?: 0
                val system = flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                if (!CornerScope.accepts(lpparam.packageName, lpparam.processName, system, lpparam.isFirstApplication)) return
                // 这里仅能收到用户在框架中勾选的包。没有已知样式接口的系统应用保留原样。
                if (lpparam.packageName != IosBarConfig.LAUNCHER_PACKAGE &&
                    !CornerHook.hasOriginStyle(lpparam.classLoader)) {
                    XposedBridge.log("StatusOS: ${lpparam.packageName} does not expose compatible OriginUI corner APIs")
                    return
                }
                if (HookConfig().surfaceOptions().unifiedCorners) {
                    CornerHook.onStartup(lpparam.packageName, lpparam.classLoader)
                } else {
                    XposedBridge.log("StatusOS ${BuildConfig.VERSION_NAME}: unified corners disabled for ${lpparam.packageName}")
                }
            }
        }
    }

    private fun hookSelf(classLoader: ClassLoader) {
        runCatching {
            val statusClass = XposedHelpers.findClass(ModuleStatus::class.java.name, classLoader)
            XposedHelpers.findAndHookMethod(statusClass, "isModuleActive", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = true
                }
            })
            XposedHelpers.findAndHookMethod(statusClass, "getActiveVersion", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    param.result = BuildConfig.VERSION_NAME
                }
            })
        }
    }
}
