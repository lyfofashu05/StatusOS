package io.github.lyfofashu05.statusos.xposed.surface

import android.annotation.SuppressLint
import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ImageView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import io.github.lyfofashu05.statusos.model.ControlCenterDesign

/** 媒体插件在换图时重建轮廓提供器。只在原生轮廓算完后改变该封面的半径，保留图片与触摸区域。 */
internal class ControlMediaCover(
    private val card: ViewGroup,
    private val outerRadius: Int
) : View.OnLayoutChangeListener {
    private var attached = false
    private var image: ImageView? = null
    private var hook: XC_MethodHook.Unhook? = null
    private val bounds = Rect()
    private var radius: Float? = null
    private var reported = false

    fun attach() {
        if (attached) return
        attached = true
        card.addOnLayoutChangeListener(this)
        refresh()
    }

    fun detach() {
        if (!attached) return
        attached = false
        card.removeOnLayoutChangeListener(this)
        unbind()
    }

    override fun onLayoutChange(
        v: View, l: Int, t: Int, r: Int, b: Int, oldL: Int, oldT: Int, oldR: Int, oldB: Int
    ) = refresh()

    // 卡片由另一套资源和类加载器异步装入，宿主资源表无法解析它的封面。
    @SuppressLint("DiscouragedApi")
    private fun refresh() {
        val widget = card.getChildAt(0) ?: return unbind()
        val id = widget.resources.getIdentifier("siv_cover_img", "id", "com.vivo.musicmixcard")
        val cover = widget.findViewById<View>(id) as? ImageView ?: return unbind()
        val type = cover.outlineProvider?.javaClass
        // 首次布局可能还在使用系统默认提供器，绝不能挂接框架的公共轮廓方法。
        if (type == null || type.classLoader !== widget.javaClass.classLoader ||
            type.classLoader === ViewOutlineProvider::class.java.classLoader) return unbind()
        if (image !== cover || hook?.hookedMethod?.declaringClass != type) {
            unbind()
            installPart("Control Center media cover") {
                val method = type.getDeclaredMethod("getOutline", View::class.java, Outline::class.java)
                hook = XposedBridge.hookMethod(method, outlineHook)
                image = cover
            }
        }
        cover.getDrawingRect(bounds)
        card.offsetDescendantRectToMyCoords(cover, bounds)
        val next = ControlCenterDesign.coverRadius(
            outerRadius, card.width, bounds.left, bounds.top, bounds.width(), bounds.height()
        )
        if (radius == next) return
        radius = next
        cover.invalidateOutline()
    }

    private val outlineHook = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            val target = image ?: return
            if (param.hasThrowable() || param.args[0] !== target) return
            val next = radius ?: return
            val outline = param.args[1] as Outline
            // 宽屏封面和竖图在方形视图里另有居中边界。沿用其原生裁剪，不把留白也裁进来。
            if (!outline.getRect(bounds) || bounds.width() != bounds.height()) return
            if (!reported) {
                XposedBridge.log("StatusOS: media cover radius ${outline.radius} → $next px, outer $outerRadius px")
                reported = true
            }
            outline.setRoundRect(bounds, next)
        }
    }

    private fun unbind() {
        hook?.unhook()
        hook = null
        radius = null
        image?.invalidateOutline()
        image = null
    }
}
