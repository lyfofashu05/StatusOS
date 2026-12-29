package io.github.lyfofashu05.statusos.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lightweight ambient animated backdrop for the iOS-style Liquid Glass settings UI.
 * Draws drifting translucent radial gradient orbs beneath frosted glass cards.
 */
class LiquidGlassBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class Orb(
        val baseX: Float,
        val baseY: Float,
        val ampX: Float,
        val ampY: Float,
        val speedX: Float,
        val speedY: Float,
        val phase: Float,
        val radiusFactor: Float,
        val colorLight: Int,
        val colorDark: Int
    )

    private val orbs = listOf(
        Orb(0.18f, 0.16f, 0.12f, 0.08f, 1.0f, 1.0f, 0.0f, 0.62f, 0x6658A6FF, 0x552A62FF),
        Orb(0.84f, 0.24f, 0.10f, 0.11f, 1.0f, 1.0f, 2.1f, 0.56f, 0x5C9D7DFF, 0x4E6842FF),
        Orb(0.28f, 0.68f, 0.14f, 0.10f, 1.0f, 1.0f, 4.0f, 0.64f, 0x5234D3C0, 0x440D9488),
        Orb(0.80f, 0.80f, 0.11f, 0.09f, 1.0f, 1.0f, 1.2f, 0.52f, 0x48FF7AB6, 0x3D9D3C72)
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shaders: Array<RadialGradient?> = arrayOfNulls(orbs.size)
    private var shaderRadius: Float = -1f
    private var phase: Float = 0f
    private var animator: ValueAnimator? = null

    private val isNight: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun startAnimation() {
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, (2.0 * PI).toFloat()).apply {
            duration = 22_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { va ->
                phase = (va.animatedValue as? Float) ?: 0f
                invalidate()
            }
            start()
        }
    }

    private fun ensureShaders(baseDim: Float) {
        if (baseDim <= 0f || baseDim == shaderRadius) return
        shaderRadius = baseDim
        val dark = isNight
        shaders = Array(orbs.size) { i ->
            val orb = orbs[i]
            val c = if (dark) orb.colorDark else orb.colorLight
            RadialGradient(
                0f, 0f, baseDim * orb.radiusFactor,
                intArrayOf(c, c and 0x00FFFFFF),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val dark = isNight
        canvas.drawColor(if (dark) 0xFF07090F.toInt() else 0xFFEEF2F9.toInt())

        ensureShaders(minOf(w, h) * 1.15f)
        for (i in orbs.indices) {
            val orb = orbs[i]
            val shader = shaders[i] ?: continue
            val t = phase + orb.phase
            val cx = w * (orb.baseX + orb.ampX * sin(t * orb.speedX).toFloat())
            val cy = h * (orb.baseY + orb.ampY * cos(t * orb.speedY).toFloat())
            paint.shader = shader
            canvas.save()
            canvas.translate(cx, cy)
            canvas.drawCircle(0f, 0f, shaderRadius * orb.radiusFactor, paint)
            canvas.restore()
        }
    }
}
