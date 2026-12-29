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
    private const val INSTANCE = "com.android.systemui.shared.plugins.PluginInstance"
    private const val PLUGIN_PKG = "com.vivo.systemuiplugin"
    private val loaders = WeakHashMap<ClassLoader, Boolean>()
    private var installed = false

    private fun findFieldByType(target: Any, type: Class<*>): Any? {
        var cls: Class<*>? = target.javaClass
        while (cls != null && cls != Any::class.java) {
            for (f in cls.declaredFields) {
                if (type.isAssignableFrom(f.type)) {
                    f.isAccessible = true
                    val v = runCatching { f.get(target) }.getOrNull()
                    if (v != null) return v
                }
            }
            cls = cls.superclass
        }
        return null
    }

    private fun isTargetPluginLoader(loader: ClassLoader, targetObj: Any): Boolean {
        val appInfo = (runCatching { XposedHelpers.getObjectField(targetObj, "pluginAppInfo") as? ApplicationInfo }.getOrNull()
            ?: findFieldByType(targetObj, ApplicationInfo::class.java) as? ApplicationInfo)
        if (appInfo?.packageName == PLUGIN_PKG) return true
        return runCatching {
            loader.loadClass("com.vivo.systemuiplugin.systemui.volume.VivoVolumeDialogImpl")
            true
        }.getOrDefault(false)
    }

    @Synchronized
    fun install(host: ClassLoader, options: SurfaceOptions) {
        if (installed) return
        val factory = XposedHelpers.findClassIfExists(FACTORY, host)
        val instance = XposedHelpers.findClassIfExists(INSTANCE, host)
        if (factory == null && instance == null) {
            val msg = "StatusOS: neither PluginFactory nor PluginInstance found"
            android.util.Log.w("StatusOS", msg)
            XposedBridge.log(msg)
            return
        }
        installed = true
        val startMsg = "StatusOS ${BuildConfig.VERSION_NAME}: SystemUI started, volume=${options.iosVolume}, corners=${options.unifiedCorners}, controlCenter=${options.iosControlCenter}"
        android.util.Log.i("StatusOS", startMsg)
        XposedBridge.log(startMsg)
        if (!options.needsPlugin) return

        val hookCallback = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val res = param.result
                val plugin: ClassLoader = when (res) {
                    is ClassLoader -> res
                    is Context -> res.classLoader
                    null -> (findFieldByType(param.thisObject, ClassLoader::class.java) as? ClassLoader) ?: return
                    else -> {
                        val cl = res.javaClass.classLoader
                        if (cl != null && cl !== host) cl
                        else (findFieldByType(param.thisObject, ClassLoader::class.java) as? ClassLoader) ?: return
                    }
                }
                if (plugin === host) return
                if (!isTargetPluginLoader(plugin, param.thisObject)) return
                synchronized(loaders) { if (loaders.put(plugin, true) != null) return }
                val context = (runCatching { XposedHelpers.getObjectField(param.thisObject, "hostContext") as? Context }.getOrNull()
                    ?: findFieldByType(param.thisObject, Context::class.java) as? Context)
                val msg = "StatusOS: intercepted $PLUGIN_PKG via ${param.method.declaringClass.simpleName}.${param.method.name} (volume=${options.iosVolume}, cc=${options.iosControlCenter}, corners=${options.unifiedCorners})"
                android.util.Log.i("StatusOS", msg)
                XposedBridge.log(msg)
                if (options.unifiedCorners && context != null) installPart("Control Center & Volume corners") {
                    CornerHook.installPlugin(plugin, DisplayCorners.read(context))
                }
                if (options.iosControlCenter) installPart("Split Control Center") {
                    ControlCenterHook(plugin, options.unifiedCorners).install()
                }
                if (options.iosVolume) installPart("Volume Panel") { VolumeHook(plugin).install() }
            }
        }
        val methods = listOf("createClassLoader", "createPlugin", "createPluginContext", "loadPlugin", "getPluginClassLoader")
        var hookedCount = 0
        for (cls in listOfNotNull(factory, instance)) {
            for (m in methods) {
                val unhooks = runCatching { XposedBridge.hookAllMethods(cls, m, hookCallback) }.getOrNull()
                if (!unhooks.isNullOrEmpty()) {
                    hookedCount += unhooks.size
                    android.util.Log.i("StatusOS", "hooked ${cls.simpleName}.$m (${unhooks.size})")
                }
            }
        }
        android.util.Log.i("StatusOS", "Plugin hooks ready: count=$hookedCount")
    }
}
