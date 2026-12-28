package io.github.lyfofashu05.statusos.xposed.surface

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewTreeObserver
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.model.SurfaceDesign
import java.lang.reflect.Field

/** 仅重绘简洁音量条。档位、设备路由、手势、听力保护和展开面板交给原控制器。 */
internal class VolumeHook(loader: ClassLoader) {
    private companion object {
        const val PACKAGE = "com.vivo.systemuiplugin.systemui.volume."
        const val DIALOG = PACKAGE + "VivoVolumeDialogImpl"
        const val SLIDER = PACKAGE + "VivoVolumeSeekbar"
        const val LISTENER_KEY = "statusos.volume.symbols"
    }

    private val dialog = loader.loadClass(DIALOG)
    private val slider = loader.loadClass(SLIDER)
    private val progress = loader.loadClass(SLIDER + "Progress")
    private val background = loader.loadClass(SLIDER + "Background")
    private val row = loader.loadClass(DIALOG + "\$VolumeRow")
    private val streamState = row.field("ss")
    private val bluetooth = streamState.type.field("routedToBluetooth")
    private val muted = streamState.type.field("muted")
    private val appMedia = row.field("isAppMedia")
    private val stream = row.field("stream")
    private val icon = row.field("iconContent")
    private val expand = slider.field("mExpandButton")
    private val rowField = slider.field("mRow")
    private val progressView = slider.field("mProgressView")
    private val isBrief = slider.field("mIsBriefSeekbar")
    private val isSingle = slider.field("mIsSingleSeekbar")
    private val progressField = progress.field("mCurrentProgress")
    private val maximum = progress.field("mMaxProgress")
    private val painter = VolumePainter()
    private var firstDraw = true
    private var firstCompact = true

    private fun Class<*>.field(name: String): Field = XposedHelpers.findField(this, name)

    fun install() {
        val attach = slider.getDeclaredMethod("onAttachedToWindow")
        val detach = slider.getDeclaredMethod("onDetachedFromWindow")
        val briefDialog = dialog.field("mBriefDialog")
        val bottomDialog = dialog.field("mBottomDialog")
        val ringer = briefDialog.type.field("mRingerIconFrame")
        val bottomRinger = bottomDialog.type.field("mRingerIconFrame")
        val init = dialog.getDeclaredMethod("initDialog")
        val outlines = listOf(slider, background).map { cls ->
            cls.getDeclaredMethod("getRadius") to CapsuleRadius(cls)
        }
        outlines.forEach { (method, callback) -> XposedBridge.hookMethod(method, callback) }

        // 相同的滑块在收窄、拖动、切换音频输出时会被挂载多次，绑定与解绑必须成对。
        XposedBridge.hookMethod(attach, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val host = param.thisObject as View
                if (!isBrief.getBoolean(host) && !isSingle.getBoolean(host)) return
                val item = rowField.get(host)
                if (item != null && appMedia.getBoolean(item)) return
                val liquid = progressView.get(host) as? View ?: return
                val layer = VolumeLayer(host, liquid, item)
                XposedHelpers.setAdditionalInstanceField(host, LISTENER_KEY, layer)
                host.overlay.add(layer)
                host.viewTreeObserver.addOnPreDrawListener(layer)
            }
        })
        XposedBridge.hookMethod(detach, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                val host = param.thisObject as View
                val layer = XposedHelpers.removeAdditionalInstanceField(host, LISTENER_KEY)
                    as? VolumeLayer ?: return
                layer.detach()
            }
        })

        // 简洁态仅留一条胶囊。原生展开面板仍可调节响铃，隐藏的快捷键不能继续响应点击。
        XposedBridge.hookMethod(init, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                briefDialog.get(param.thisObject)?.let { (ringer.get(it) as? View)?.let(::BriefRingerVisibility) }
                bottomDialog.get(param.thisObject)?.let { (bottomRinger.get(it) as? View)?.let(::BriefRingerVisibility) }
            }
        })
    }

    /**
     * 进度控件有独立的染色材质，在它自己的 onDraw 内绘制会把深色图标一起染白。
     * 把液位与符号放在父滑块的绘制层，复用下面的原生动态模糊，不新增窗口或触摸区域。
     */
    private inner class VolumeLayer(
        private val host: View,
        private val liquid: View,
        private val item: Any?
    ) : Drawable(), ViewTreeObserver.OnPreDrawListener {
        private val symbol = item?.let(icon::get) as? View
        private val more = expand.get(host) as? View
        private val density = host.resources.displayMetrics.density
        private val single = isSingle.getBoolean(host)
        private val outline = Path()
        private var fill = -1f
        private var glyph = SurfaceDesign.Glyph.SPEAKER
        private var expandedAction = false
        private val liquidAlpha = liquid.alpha
        private val symbolAlpha = symbol?.alpha
        private val moreAlpha = more?.alpha

        override fun onPreDraw(): Boolean {
            if (!host.isShown || liquid.width <= 0 || liquid.height <= 0) return true
            val max = maximum.getInt(liquid)
            if (max <= 0) return true
            val next = SurfaceDesign.fillFraction(progressField.getInt(liquid), max)
            val device = item?.let(streamState::get)
            val nextGlyph = SurfaceDesign.glyph(
                item?.let(stream::getInt) ?: 3,
                device != null && muted.getBoolean(device),
                device != null && bluetooth.getBoolean(device), next
            )
            val action = more?.visibility == View.VISIBLE
            // 原生动画会修改透明度。保留展开按钮原有的点击和无障碍动作。
            if (liquid.alpha != 0f) liquid.alpha = 0f
            if (symbol != null && symbol.alpha != 0f) symbol.alpha = 0f
            if (more != null && more.alpha != 0f) more.alpha = 0f
            setBounds(liquid.left, liquid.top, liquid.right, liquid.bottom)
            if (next != fill || glyph != nextGlyph || action != expandedAction) {
                fill = next
                glyph = nextGlyph
                expandedAction = action
                invalidateSelf()
            }
            return true
        }

        override fun onBoundsChange(bounds: Rect) {
            outline.rewind()
            val radius = bounds.width() / 2f
            outline.addRoundRect(0f, 0f, bounds.width().toFloat(), bounds.height().toFloat(),
                radius, radius, Path.Direction.CW)
        }

        override fun draw(canvas: Canvas) {
            if (fill < 0f || bounds.isEmpty) return
            val mark = canvas.save()
            try {
                canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
                canvas.clipPath(outline)
                painter.draw(canvas, bounds.width().toFloat(), bounds.height().toFloat(),
                    density, fill, glyph, single, expandedAction)
            } finally {
                canvas.restoreToCount(mark)
            }
            if (if (single) firstCompact else firstDraw) {
                XposedBridge.log("StatusOS: volume draw ${bounds.width()}×${bounds.height()}, slim=$single")
                if (single) firstCompact = false else firstDraw = false
            }
        }

        fun detach() {
            host.viewTreeObserver.removeOnPreDrawListener(this)
            host.overlay.remove(this)
            liquid.alpha = liquidAlpha
            if (symbolAlpha != null) symbol?.alpha = symbolAlpha
            if (moreAlpha != null) more?.alpha = moreAlpha
        }

        // 整体透明度由原生父控件动画控制，绘制层不接受额外的颜色滤镜。
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("System no longer queries opacity")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** 背景与阴影共用实时宽度，收窄时保持轮廓对齐。 */
    private inner class CapsuleRadius(cls: Class<*>) : XC_MethodHook() {
        private val brief = cls.field("mIsBriefSeekbar")
        private val single = cls.field("mIsSingleSeekbar")
        private val width = cls.field("mCurrentWidth")
        private val narrowWidth = cls.field("mSingleSeekbarWidth")
        override fun afterHookedMethod(param: MethodHookParam) {
            val view = param.thisObject
            val pixels = when {
                single.getBoolean(view) -> narrowWidth.getInt(view)
                brief.getBoolean(view) -> width.getInt(view)
                else -> return
            }
            if (pixels > 0) param.result = pixels / 2
        }
    }
}
