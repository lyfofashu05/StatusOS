package io.github.lyfofashu05.statusos.xposed.surface

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

/**
 * 把明暗和沿边高光画在控件自己的背景上。系统按底色决定是否启用模糊，所以保留它的颜色和材质。
 * 不接收触摸，不抓取壁纸。主滑杆与磁贴直接使用系统维护的裁剪路径，和按压时的伸缩同步。
 */
internal class ControlGlass(
    private val host: View,
    private val surface: Surface,
    private val nativePath: Path? = null,
    private val mediaRadius: Float = 0f
) : Drawable(), View.OnLayoutChangeListener {
    enum class Surface { TILE, CARD, MEDIA, TRACK, LEVEL }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * host.resources.displayMetrics.density
    }
    private val shape = nativePath ?: Path()
    private var active = false
    private var opacity = 255
    private var attached = false

    fun attach() {
        if (attached) return
        attached = true
        setBounds(0, 0, host.width, host.height)
        host.overlay.add(this)
        host.addOnLayoutChangeListener(this)
    }

    fun detach() {
        if (!attached) return
        host.removeOnLayoutChangeListener(this)
        host.overlay.remove(this)
        attached = false
    }

    fun setLit(lit: Boolean) {
        if (lit == active) return
        active = lit
        invalidateSelf()
    }

    override fun onLayoutChange(
        v: View, l: Int, t: Int, r: Int, b: Int, oldL: Int, oldT: Int, oldR: Int, oldB: Int
    ) {
        if (r - l != bounds.width() || b - t != bounds.height()) setBounds(0, 0, r - l, b - t)
    }

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty || surface == Surface.LEVEL) return
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (nativePath == null) {
            // 播放器外框由媒体插件提供，不持有系统磁贴的背景对象。
            shape.rewind()
            shape.addRoundRect(0f, 0f, w, h, mediaRadius, mediaRadius, Path.Direction.CW)
        }
        // 只在大小改变时创建渐变。高光明暗不对称，避免关闭态看起来像一圈白色边框。
        rim.shader = LinearGradient(
            w * .26f, 0f, w * .74f, h,
            intArrayOf(0xEFFFFFFF.toInt(), 0x61FFFFFF, 0x19FFFFFF, 0x37FFFFFF, 0xCFFFFFFF.toInt()),
            floatArrayOf(0f, .15f, .50f, .83f, 1f), Shader.TileMode.CLAMP
        )
        fill.shader = LinearGradient(
            0f, 0f, 0f, h, intArrayOf(0x39FFFFFF, 0x16FFFFFF, 0x09FFFFFF, 0x19FFFFFF),
            floatArrayOf(0f, .35f, .76f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty || opacity == 0) return
        if (surface == Surface.LEVEL) {
            // 液位由系统进度子视图裁剪，亮度和音量各自的最大值、镜像和拖动动画均保持原样。
            fill.color = 0x8FFFFFFF.toInt()
            fill.alpha = 143 * opacity / 255
            canvas.drawRect(bounds, fill)
            return
        }
        if (shape.isEmpty) return
        val checkpoint = canvas.save()
        canvas.clipPath(shape)
        when (surface) {
            Surface.TILE -> {
                if (active) canvas.drawARGB(114 * opacity / 255, 255, 255, 255)
                else canvas.drawRect(bounds, fill)
            }
            Surface.CARD -> canvas.drawRect(bounds, fill)
            // 播放内容和滑杆图标在同一层，只有边缘可以安全绘制。
            else -> Unit
        }
        canvas.drawPath(shape, rim)
        canvas.restoreToCount(checkpoint)
    }

    override fun setAlpha(alpha: Int) {
        opacity = alpha
        fill.alpha = alpha
        rim.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha(): Int = opacity

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fill.colorFilter = colorFilter
        rim.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Transparency is handled by the view itself")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
