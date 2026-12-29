package io.github.lyfofashu05.statusos.xposed

import android.content.Context
import android.content.pm.ApplicationInfo
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.config.SurfaceOptions
import io.github.lyfofashu05.statusos.model.DisplayCorners
import io.github.lyfofashu05.statusos.xposed.surface.ControlCenterHook
import io.github.lyfofashu05.statusos.xposed.surface.CornerHook
import io.github.lyfofashu05.statusos.xposed.surface.VolumeHook
import io.github.lyfofashu05.statusos.xposed.surface.installPart
import java.util.WeakHashMap

/** 仅在系统界面主进程工作。原子岛进程既不需要注入，也不需要改变它的通知策略。 */
internal object SystemSurfaceHook {
    private const val FACTORY = "com.android.systemui.shared.plugins.PluginInstance\$PluginFactory"
    private val loaders = WeakHashMap<ClassLoader, Boolean>()
    private var installed = false

    @Synchronized
    fun install(host: ClassLoader, options: SurfaceOptions) {
        if (installed) return
        val factory = XposedHelpers.findClassIfExists(FACTORY, host) ?: run {
            XposedBridge.log("StatusOS: system plugin factory not found")
            return
        }
        installed = true
        XposedBridge.log("StatusOS ${BuildConfig.VERSION_NAME}: SystemUI started, volume=" +
            options.iosVolume + ", corners=" + options.unifiedCorners + ", controlCenter=" + options.iosControlCenter)
        if (!options.needsPlugin) return

        val hookCallback = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val plugin = (param.result as? ClassLoader)
                    ?: runCatching { XposedHelpers.getObjectField(param.thisObject, "pluginClassLoader") as? ClassLoader }.getOrNull()
                    ?: return
                val app = runCatching { XposedHelpers.getObjectField(param.thisObject, "pluginAppInfo") as? ApplicationInfo }.getOrNull() ?: return
                if (app.packageName != "com.vivo.systemuiplugin") return
                synchronized(loaders) { if (loaders.put(plugin, true) != null) return }
                val context = XposedHelpers.getObjectField(param.thisObject, "hostContext") as Context
                val msg = "StatusOS: intercepted com.vivo.systemuiplugin (volume=${options.iosVolume}, controlCenter=${options.iosControlCenter}, corners=${options.unifiedCorners})"
                android.util.Log.i("StatusOS", msg)
                XposedBridge.log(msg)
                if (options.unifiedCorners) installPart("Control Center & Volume corners") {
                    CornerHook.installPlugin(plugin, DisplayCorners.read(context))
                }
                if (options.iosControlCenter) installPart("Split Control Center") {
                    ControlCenterHook(plugin, options.unifiedCorners).install()
                }
                if (options.iosVolume) installPart("Volume Panel") { VolumeHook(plugin).install() }
            }
        }
        android.util.Log.i("StatusOS", "StatusOS ${BuildConfig.VERSION_NAME}: hooking PluginFactory (volume=${options.iosVolume}, cc=${options.iosControlCenter}, corners=${options.unifiedCorners})")
        XposedBridge.hookAllMethods(factory, "createClassLoader", hookCallback)
        runCatching { XposedBridge.hookAllMethods(factory, "createPlugin", hookCallback) }
    }
}
