package io.github.lyfofashu05.statusos.xposed.surface

import android.app.Application
import android.content.Context
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.model.DisplayCorners
import io.github.lyfofashu05.statusos.model.ScreenCorners

/** 只修改组件的设计半径。分组通知相邻角的开合比例、模糊、阴影仍由 ROM 同步管理。 */
internal object CornerHook {
    private const val HOST_PICKER = "com.vivo.systemui.statusbar.utils.VivoColorAndCornerPicker"
    private const val OUTLINE = "com.android.systemui.statusbar.notification.row.ExpandableOutlineView"
    private const val PLUGIN_PICKER = "com.vivo.systemuiplugin.systemui.qs.external.VivoColorAndCornerPicker"
    private const val VOLUME = "com.vivo.systemuiplugin.systemui.volume.VivoVolumeDialogImpl"
    private const val STYLE = "com.originui.core.utils.VThemeIconUtils"
    private const val WIDGETS = "com.vivo.systemuiplugin.keyguard.appwidget.WidgetContainer"
    private const val MEDIA = "com.vivo.systemuiplugin.keyguard.legacy.keyguard.presenter.remotewidget.RemoteWidgetBlurHelper"

    fun hasOriginStyle(loader: ClassLoader): Boolean {
        val type = XposedHelpers.findClassIfExists(STYLE, loader) ?: return false
        val api = XposedHelpers.findMethodExactIfExists(
            type, "getFilletByStyle", Context::class.java, Integer.TYPE, java.lang.Boolean.TYPE, Integer.TYPE
        )
        return api != null && api.returnType == Integer.TYPE && java.lang.reflect.Modifier.isStatic(api.modifiers)
    }

    /** 包加载回调早于 Application 创建。在宿主初始化前拿到屏幕参数，不在绘制时反复查询显示服务。 */
    fun onStartup(packageName: String, loader: ClassLoader) {
        XposedHelpers.findAndHookMethod(Application::class.java, "attach", Context::class.java,
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val context = param.args[0] as Context
                    if (context.packageName != packageName) return
                    val corners = runCatching { DisplayCorners.read(context) }.getOrElse {
                        XposedBridge.log("StatusOS: failed to read screen corners for $packageName; keeping host outline")
                        XposedBridge.log(it)
                        return
                    }
                    XposedBridge.log("StatusOS ${BuildConfig.VERSION_NAME}: $packageName corners=${corners.panel} px, " +
                        "shortSide=${corners.shortSide} px, density=${corners.density}")
                    installPart("$packageName native cards") {
                        val method = if (packageName == IosBarConfig.LAUNCHER_PACKAGE) "l" else "getFilletByStyle"
                        installStyle(loader.loadClass(STYLE), corners, method)
                    }
                    when (packageName) {
                        IosBarConfig.SYSTEMUI_PACKAGE -> installPart("Notification corners") { installHost(loader, corners) }
                        IosBarConfig.LAUNCHER_PACKAGE -> LauncherCornerHook.install(loader, corners)
                    }
                }
            })
    }

    private fun installStyle(type: Class<*>, corners: ScreenCorners, method: String = "getFilletByStyle") {
        type.getDeclaredMethod(
            method, Context::class.java, Integer.TYPE, java.lang.Boolean.TYPE, Integer.TYPE
        ).radius("System groups & dialogs") {
            corners.originStyle(it.args[1] as Int, it.args[2] as Boolean)
        }
    }

    private fun installHost(loader: ClassLoader, corners: ScreenCorners) {
        val picker = loader.loadClass(HOST_PICKER)
        val outline = loader.loadClass(OUTLINE)
        val intType = Integer.TYPE
        val initial = picker.getDeclaredMethod("getNotificationDefFillet", intType, Context::class.java)
        val refresh = outline.getDeclaredMethod("onSystemFilletChanged", intType, intType)
        initial.radius { corners.card }
        XposedBridge.hookMethod(refresh, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                param.args[0] = corners.card
            }
        })
    }

    fun installPlugin(loader: ClassLoader, corners: ScreenCorners) {
        // 插件既可能有自己的 OriginUI，也可能复用宿主。仅对独立加载的类再安装一次。
        val style = XposedHelpers.findClassIfExists(STYLE, loader)
        if (style != null && style.classLoader == loader) {
            installPart("Plugin groups & dialogs") { installStyle(style, corners) }
        }
        installPart("Lock screen widget panel") {
            val widgets = loader.loadClass(WIDGETS)
            val panel = XposedHelpers.findField(widgets, "panelCornerRadius")
            // 单格小组件的半径是宽度的一半，保留其原生正圆。多格面板的模糊和背景读取同一字段。
            XposedHelpers.findAndHookMethod(widgets, "initUI", object : XC_MethodHook() {
                private var reported = false

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (param.hasThrowable()) return
                    val old = panel.getFloat(param.thisObject)
                    panel.setFloat(param.thisObject, corners.panel.toFloat())
                    if (!reported) {
                        XposedBridge.log("StatusOS: lock screen widget panel $old → ${corners.panel} px")
                        reported = true
                    }
                }
            })
        }
        installPart("Lock screen media card") {
            loader.loadClass(MEDIA).getDeclaredMethod("getSystemFillet").radius("Lock screen media card") {
                corners.card.toFloat()
            }
        }
        val cls = loader.loadClass(PLUGIN_PICKER)
        installPart("Control Center tile outlines") {
            // 单格背景不含下方文字。合并通知栏的 quick_qs_tile_size 与独立控制中心并非同一尺寸。
            val metric = ControlCenterMetric(loader)
            cls.getDeclaredMethod("getTileClipRadiusValue").radius {
                // 等插件的依赖和显示上下文就绪再读，避免绕过它切换密度或屏幕时的资源选择。
                ScreenCorners.tileRadius(metric.side())
            }
        }
        val methods = mapOf(
            "getRadiusValue" to corners.card,
            "getSecondPageRadiusValue" to corners.panel,
            "getVolumeRadiusValueForSeekbarAndSwitchButton" to corners.control
        ).map { (name, radius) -> cls.getDeclaredMethod(name) to radius }
        for ((method, radius) in methods) {
            method.radius { radius }
        }
        // 展开的音量容器从另一份资源读半径，需要在构造内容视图之前同步外框。
        val volume = loader.loadClass(VOLUME)
        val outer = XposedHelpers.findField(volume, "mSystemFilletForBg")
        val sheet = corners.panel
        XposedHelpers.findAndHookMethod(volume, "initDialog", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val original = outer.getInt(param.thisObject)
                if (original == sheet) return
                outer.setInt(param.thisObject, sheet)
                XposedBridge.log("StatusOS: expanded volume panel corner $original → $sheet px")
            }
        })
    }
}
