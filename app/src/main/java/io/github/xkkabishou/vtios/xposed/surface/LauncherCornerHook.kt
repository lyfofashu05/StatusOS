package io.github.xkkabishou.vtios.xposed.surface

import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import io.github.xkkabishou.vtios.model.ScreenCorners
import java.util.WeakHashMap

/** 所有处理均留在桌面进程内，保留原生 G2 曲线、模糊、标题、角标与多任务动画。 */
internal object LauncherCornerHook {
    private val plugins = WeakHashMap<ClassLoader, Boolean>()

    fun install(loader: ClassLoader, corners: ScreenCorners) {
        installPart("桌面底栏") {
            loader.loadClass("com.bbk.launcher2.ui.hotseat.NinePatchInsideBlurView")
                .getDeclaredMethod("getHotSeatBGCornerRadius").radius("桌面底栏") { corners.card }
        }
        installPart("桌面单格图标") { installIconRatio(loader, corners) }
        installPart("桌面组件、文件夹和多格图标") { FolderCornerHook.install(loader, corners) }
        installPart("最近任务插件监听") { installRecents(loader, corners) }
    }

    private fun installIconRatio(loader: ClassLoader, corners: ScreenCorners) {
        val int = Integer.TYPE
        // ItemIcon 和 SquareIcon 使用的 initFromCellWH 重载会把任意跨度写成 1×1。
        // 只在布局计算时干预，后续遮罩直接沿用已经按网格算好的半径。
        loader.loadClass("o3.b0").getDeclaredMethod("c", int, int, java.lang.Boolean.TYPE, int, int)
            .radius("图标半径占短边比例") {
                corners.singleIconRatio(it.args[3] as Int, it.args[4] as Int, it.result as Float)
            }
    }

    private fun installRecents(loader: ClassLoader, corners: ScreenCorners) {
        // 最近任务随桌面动态加载。在插件 create 缓存半径前处理，避免给独立插件进程增加作用域。
        val callback = loader.loadClass("com.android.quickstep.recents.plugin.RecentsPluginHub")
            .getDeclaredMethod(
                "onPluginLoaded", loader.loadClass("com.android.systemui.plugins.RecentsPlugin"),
                Context::class.java, loader.loadClass("com.android.systemui.plugins.PluginLifecycleManager")
            )
        XposedBridge.hookMethod(callback, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val plugin = param.args[0]?.javaClass?.classLoader ?: return
                synchronized(plugins) { if (plugins.put(plugin, true) != null) return }
                installPart("最近任务卡片") {
                    plugin.loadClass("com.vivo.recents.util.TaskCornerRadius")
                        .getDeclaredMethod("get", Context::class.java, Integer.TYPE)
                        .radius("最近任务") {
                            if (it.args[0] == null) null else corners.taskStyle(it.args[1] as Int)
                        }
                }
            }
        })
    }
}
