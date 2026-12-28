package io.github.lyfofashu05.statusos.xposed.surface

import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.ImageView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.model.ControlCenterDesign
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Role
import io.github.lyfofashu05.statusos.xposed.surface.ControlGlass.Surface
import java.util.EnumSet
import java.util.IdentityHashMap

/** 仅跟随独立控制中心实际挂载的网格项。二级面板、编辑库和锁屏播放器没有这组父子关系。 */
internal class ControlCenterHook(private val loader: ClassLoader, private val rounded: Boolean) {
    private companion object {
        const val ROOT = "com.vivo.systemuiplugin.systemui."
        const val QS = ROOT + "qs."
        const val CENTER = ROOT + "vivoqscenter.mvvm."
    }

    private val panel = loader.loadClass(CENTER + "VivoSuperQSContainer")
    private val holder = loader.loadClass(CENTER + "view.GridItemContainer")
    private val tile = loader.loadClass(QS + "tileimpl.os7.VivoBaseQSTileViewImpl")
    private val state = XposedHelpers.findField(tile, "mQSTileState")
    private val metric = ControlCenterMetric(loader)
    private val views = IdentityHashMap<View, Decoration>()
    private val symbols = IdentityHashMap<View, Role>()
    private val reported = EnumSet.noneOf(Role::class.java)

    fun install() {
        // 插件的图标按钮、媒体和滑杆都要经过磁贴的挂载与回收。只在这些边界持有视图。
        tile.after("onDetachedFromWindow") { host -> views.remove(host)?.release() }
        tile.after("handleStateChanged", state.type) { host -> views[host]?.refreshState() }
        tile.after("setEditMode", Boolean::class.javaPrimitiveType!!) { host -> views[host]?.refreshMode() }
        loader.loadClass(CENTER + "view.VivoQSContainerAdapter").after(
            "setHasLabel", Boolean::class.javaPrimitiveType!!
        ) { adapter ->
            for (item in views.values) if (item.adapter === adapter) item.refreshMode()
        }
        installPart("Control Center brightness glyph") {
            loader.loadClass(QS + "brightness.VivoLightView").after("updateIconColor", Integer.TYPE) {
                if (symbols[it] == Role.BRIGHTNESS) tintSun(it as CompoundButton)
            }
        }
        installPart("Control Center speaker") {
            val color = loader.loadClass(QS + "volume.VivoVolumeView")
                .getDeclaredMethod("updatePaintColor", Integer.TYPE)
            XposedBridge.hookMethod(color, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (symbols[param.thisObject] == Role.VOLUME) {
                        param.args[0] = ControlCenterDesign.speakerColor(param.args[0] as Int)
                    }
                }
            })
        }
        tile.after("onAttachedToWindow") { attach(it as View) }
    }

    private fun Class<*>.after(name: String, vararg args: Class<*>, action: (Any) -> Unit) {
        XposedBridge.hookMethod(getDeclaredMethod(name, *args), object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!param.hasThrowable()) action(param.thisObject)
            }
        })
    }

    private fun attach(view: View) {
        val grid = view.parent as? ViewGroup ?: return
        if (!holder.isInstance(grid) || views.containsKey(view)) return
        val params = view.member("params")
        if (XposedHelpers.getBooleanField(params, "mIsDetailTile")) return
        val spec = XposedHelpers.getObjectField(params, "mSpec") as? String ?: return
        val role = ControlCenterDesign.role(view.javaClass.simpleName, spec) ?: return
        var parent = grid.parent
        while (parent != null && !panel.isInstance(parent)) parent = parent.parent
        if (parent == null) return
        val adapter = parent.member("firstRvAdapter")
        val body = when (role) {
            Role.BRIGHTNESS, Role.VOLUME, Role.MEDIA -> view.member("customView")
            else -> view.member("iconFrame")
        } as View
        val background = when (role) {
            Role.BRIGHTNESS, Role.VOLUME -> body.member("mBar") as View
            Role.MEDIA -> body
            else -> view.member("bgView") as View
        }
        if (role == Role.BRIGHTNESS || role == Role.VOLUME) {
            if (XposedHelpers.getBooleanField(background, "mIsDetail") ||
                XposedHelpers.getBooleanField(background, "mIsMirror")) return
        }
        val item = Decoration(view, grid, adapter, body, background, role, spec)
        views[view] = item
        item.refreshMode()
        if (reported.add(role)) XposedBridge.log("StatusOS: Control Center attached ${role.name}")
    }

    private inner class Decoration(
        private val view: View,
        grid: ViewGroup,
        val adapter: Any,
        private val body: View,
        private val background: View,
        private val role: Role,
        spec: String
    ) {
        private val geometry = ControlCenterLayout(view, grid, body, role, metric.side(), metric.wide())
        private var extra = 0
        private val symbol = when (role) {
            Role.BRIGHTNESS -> background.member("mIcon") as CompoundButton
            Role.VOLUME -> body.member("mVolumeIcon") as View
            else -> null
        }
        private val button = if (role == Role.BUTTON) ControlButton(
            view.member("iconView").member("mIcon") as ImageView, spec, geometry.side
        ) else null
        // 媒体外框和内层封面使用同一个半径来源，隐藏名称后只改变卡片边长。
        private val mediaRadius = if (role == Role.MEDIA && rounded) geometry.side / 2 else null
        private val cover = mediaRadius?.let { ControlMediaCover(body as ViewGroup, it) }
        private val glass = if (role == Role.MEDIA) {
            mediaRadius?.let { ControlGlass(body, Surface.MEDIA, mediaRadius = it.toFloat()) }
        } else {
            val surface = when (role) {
                Role.BUTTON -> Surface.TILE
                Role.VOLUME, Role.BRIGHTNESS -> Surface.TRACK
                else -> Surface.CARD
            }
            ControlGlass(background, surface, background.member("mEffectHelper").member("path") as Path)
        }
        private val level = if (symbol != null) {
            ControlGlass(background.member("mProgressView") as View, Surface.LEVEL)
        } else null
        private var editing = false

        fun refreshMode() {
            editing = XposedHelpers.getBooleanField(view, "isEditMode")
            val labels = XposedHelpers.getBooleanField(adapter, "hasLabel")
            val portrait = view.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            extra = ControlCenterDesign.insetChange(geometry.side, labels, editing, rounded, portrait)
            if (editing) {
                resize(0)
                removeStyle()
                return
            }
            glass?.attach()
            cover?.attach()
            level?.attach()
            if (symbol != null && symbols.put(symbol, role) == null) {
                if (symbol is CompoundButton) tintSun(symbol)
                else XposedHelpers.callMethod(symbol, "updatePaintColor", XposedHelpers.getIntField(symbol, "mColor"))
            }
            refreshState()
        }

        fun refreshState() {
            if (editing) return
            resize(extra)
            if (button == null) return
            val current = state.get(view) ?: return
            val value = XposedHelpers.getIntField(current, "state")
            val restricted = XposedHelpers.getBooleanField(current, "disabledByPolicy") ||
                XposedHelpers.getBooleanField(current, "forbid")
            button.refresh(value, restricted)
            glass?.setLit(value == 2 && !restricted)
        }

        private fun removeStyle() {
            glass?.detach()
            cover?.detach()
            level?.detach()
            button?.restore()
            if (symbol != null && symbols.remove(symbol) != null) {
                if (role == Role.BRIGHTNESS) XposedHelpers.callMethod(symbol, "updateIconColor",
                    XposedHelpers.getIntField(symbol, "mIconColor"))
                else XposedHelpers.callMethod(body, "updateThemeColor")
            }
        }

        private fun resize(change: Int) {
            val radius = geometry.apply(change) ?: return
            // 大卡保留统一圆角，亮度和音量的轮廓及阴影共同跟随胶囊短边。
            when (role) {
                Role.CONNECT, Role.MEDIA -> Unit
                Role.BRIGHTNESS, Role.VOLUME -> {
                    XposedHelpers.setIntField(background, "mRealRadius", radius)
                    XposedHelpers.callMethod(background, "updateRadius", radius.toFloat(), radius.toFloat(), false)
                }
                else -> {
                    val helper = background.member("mEffectHelper")
                    XposedHelpers.callMethod(helper, "useTileRadius", radius == geometry.side / 2)
                    XposedHelpers.callMethod(helper, "setCustomRadius", radius.toFloat(), radius.toFloat())
                }
            }
        }

        fun release() {
            removeStyle()
            resize(0)
        }
    }

    private fun tintSun(icon: CompoundButton) {
        // 系统的 updateIconColor 接收资源编号。只修改解析后的画笔，不干扰自动亮度的 A 字镂空。
        if (!icon.isChecked || !XposedHelpers.getBooleanField(icon, "mIsAutoIcon")) return
        (icon.member("mCirclePaint") as Paint).color = ControlCenterDesign.SUN
        (icon.member("mLinePaint") as Paint).color = ControlCenterDesign.RAYS
        icon.invalidate()
    }
}

internal fun Any.member(name: String): Any =
    checkNotNull(XposedHelpers.getObjectField(this, name)) { "Control Center ${javaClass.simpleName}.$name is null" }
