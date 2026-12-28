package io.github.lyfofashu05.statusos.xposed.ui

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.style.ReplacementSpan
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

/**
 * Draws the traced OriginOS silent bell, vibrate phone-with-bars glyph, and Focus moon
 * directly beside the clock, with smooth entrance/feedback micro-animations.
 */
object IosStatusGlyphs {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val cut = Path()
    private val slashPath = Path()
    private val rect = RectF()
    private val matrix = Matrix()

    /**
     * Focus crescent moon filling a square of [size] at ([left], [top]).
     */
    fun drawMoon(canvas: Canvas, left: Float, top: Float, size: Float, color: Int, progress: Float = 1f) {
        val p = progress.coerceIn(0f, 1f)
        val scale = springScale(p)
        val saved = canvas.save()
        canvas.scale(scale, scale, left + size * 0.5f, top + size * 0.5f)
        path.reset()
        path.addCircle(left + size * 0.520f, top + size * 0.480f, size * 0.520f, Path.Direction.CW)
        cut.reset()
        cut.addCircle(left + size * 0.775f, top + size * 0.220f, size * 0.440f, Path.Direction.CW)
        path.op(cut, Path.Op.DIFFERENCE)
        paint.color = applyAlpha(color, p)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    /**
     * Traced OriginOS silent icon: rounded solid bell dome with soft top knob, flared rounded
     * bottom skirt, detached half-circle clapper, and bold 45° diagonal slash with cutout gap.
     * Animates with a subtle bell swing and scale pop when activated.
     */
    fun drawBellSlash(canvas: Canvas, left: Float, top: Float, size: Float, color: Int, progress: Float = 1f) {
        val s = size
        val p = progress.coerceIn(0f, 1f)
        val damp = 1f - p
        val swingDeg = sin(p * 4.0 * PI).toFloat() * damp * 15f
        val scale = springScale(p)
        val pivotX = left + s * 0.50f
        val pivotY = top + s * 0.14f

        val saved = canvas.save()
        canvas.translate(0f, 0f)
        canvas.scale(scale, scale, left + s * 0.50f, top + s * 0.50f)
        canvas.rotate(swingDeg, pivotX, pivotY)

        path.reset()
        // Smooth dome bell + top handle + flared rounded skirt.
        path.moveTo(left + s * 0.50f, top + s * 0.04f)
        path.cubicTo(left + s * 0.65f, top + s * 0.04f, left + s * 0.79f, top + s * 0.16f, left + s * 0.80f, top + s * 0.36f)
        path.cubicTo(left + s * 0.805f, top + s * 0.54f, left + s * 0.86f, top + s * 0.63f, left + s * 0.915f, top + s * 0.695f)
        path.cubicTo(left + s * 0.95f, top + s * 0.735f, left + s * 0.93f, top + s * 0.79f, left + s * 0.865f, top + s * 0.79f)
        path.lineTo(left + s * 0.135f, top + s * 0.79f)
        path.cubicTo(left + s * 0.07f, top + s * 0.79f, left + s * 0.05f, top + s * 0.735f, left + s * 0.085f, top + s * 0.695f)
        path.cubicTo(left + s * 0.14f, top + s * 0.63f, left + s * 0.195f, top + s * 0.54f, left + s * 0.20f, top + s * 0.36f)
        path.cubicTo(left + s * 0.21f, top + s * 0.16f, left + s * 0.35f, top + s * 0.04f, left + s * 0.50f, top + s * 0.04f)
        path.close()

        // Detached rounded half-circle clapper centered below the bell skirt.
        val clapperR = s * 0.14f
        val clapperTop = top + s * 0.845f
        rect.set(
            left + s * 0.50f - clapperR,
            clapperTop - clapperR,
            left + s * 0.50f + clapperR,
            clapperTop + clapperR
        )
        path.moveTo(left + s * 0.50f + clapperR, clapperTop)
        path.arcTo(rect, 0f, 180f, false)
        path.close()

        // Cut clean diagonal channel and union a bold rounded 45° slash from top-left to bottom-right.
        buildRoundedSlash(cut, left + s * 0.505f, top + s * 0.495f, s * 1.24f, s * 0.205f)
        path.op(cut, Path.Op.DIFFERENCE)
        val slashLen = s * (0.25f + 0.94f * p.coerceAtMost(1f))
        buildRoundedSlash(slashPath, left + s * 0.505f, top + s * 0.495f, slashLen, s * 0.095f)
        path.op(slashPath, Path.Op.UNION)

        paint.color = applyAlpha(color, p)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(saved)
    }

    /**
     * Traced OriginOS vibrate icon: solid rounded vertical smartphone body flanked on each side
     * by two straight vertical round-capped pill bars (inner taller, outer shorter).
     * Animates with a crisp damped horizontal buzz shake and pulsing side bars when activated.
     */
    fun drawVibrate(canvas: Canvas, left: Float, top: Float, size: Float, color: Int, progress: Float = 1f) {
        val s = size
        val p = progress.coerceIn(0f, 1f)
        val damp = 1f - p
        val shakeX = sin(p * 6.0 * PI).toFloat() * damp * s * 0.11f
        val barAlpha = applyAlpha(color, (0.35f + 0.65f * p).coerceAtMost(1f))
        val bodyAlpha = applyAlpha(color, p)
        val scale = springScale(p)
        val cy = top + s * 0.50f

        val saved = canvas.save()
        canvas.scale(scale, scale, left + s * 0.50f, cy)
        canvas.translate(shakeX, 0f)

        // Centered vertical rounded phone body.
        paint.color = bodyAlpha
        val bodyW = s * 0.36f
        val bodyH = s * 0.68f
        val bodyL = left + (s - bodyW) * 0.5f
        val bodyT = cy - bodyH * 0.5f
        rect.set(bodyL, bodyT, bodyL + bodyW, bodyT + bodyH)
        canvas.drawRoundRect(rect, s * 0.085f, s * 0.085f, paint)

        // Side vertical pill bars (inner taller, outer shorter) matching OriginOS vibrate glyph.
        val barW = s * 0.068f
        val barR = barW * 0.5f
        val innerGap = s * 0.072f
        val outerGap = s * 0.062f
        val innerScale = 1f + sin(p * 4.0 * PI).toFloat() * damp * 0.14f
        val outerScale = 1f + sin(p * 4.0 * PI - 0.7).toFloat() * damp * 0.22f
        val innerH = s * 0.34f * innerScale
        val outerH = s * 0.16f * outerScale
        val outerOffsetX = damp * sin(p * 4.0 * PI).toFloat() * s * 0.03f

        paint.color = barAlpha

        // Left inner bar
        val liL = bodyL - innerGap - barW
        rect.set(liL, cy - innerH * 0.5f, liL + barW, cy + innerH * 0.5f)
        canvas.drawRoundRect(rect, barR, barR, paint)

        // Right inner bar
        val riL = bodyL + bodyW + innerGap
        rect.set(riL, cy - innerH * 0.5f, riL + barW, cy + innerH * 0.5f)
        canvas.drawRoundRect(rect, barR, barR, paint)

        // Left outer bar
        val loL = liL - outerGap - barW - outerOffsetX
        rect.set(loL, cy - outerH * 0.5f, loL + barW, cy + outerH * 0.5f)
        canvas.drawRoundRect(rect, barR, barR, paint)

        // Right outer bar
        val roL = riL + barW + outerGap + outerOffsetX
        rect.set(roL, cy - outerH * 0.5f, roL + barW, cy + outerH * 0.5f)
        canvas.drawRoundRect(rect, barR, barR, paint)

        canvas.restoreToCount(saved)
    }

    private fun springScale(p: Float): Float {
        if (p >= 1f) return 1f
        val overshoot = 1f + sin(p * PI).toFloat() * (1f - p) * 0.14f
        return (0.72f + 0.28f * p) * overshoot
    }

    private fun applyAlpha(color: Int, factor: Float): Int {
        val a = (android.graphics.Color.alpha(color) * factor.coerceIn(0f, 1f)).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun buildRoundedSlash(out: Path, cx: Float, cy: Float, length: Float, thickness: Float) {
        out.reset()
        val halfL = length * 0.5f
        val halfT = thickness * 0.5f
        rect.set(cx - halfL, cy - halfT, cx + halfL, cy + halfT)
        out.addRoundRect(rect, halfT, halfT, Path.Direction.CW)
        matrix.setRotate(45f, cx, cy)
        out.transform(matrix)
    }
}

/**
 * Animated icon rendered inline immediately beside the clock text so it moves tightly
 * with the clock and auto-adjusts when hidden (zero leftover gap).
 */
class IosStatusAccessorySpan(
    val kind: Kind,
    private val gapPx: Float,
    private val sizePx: Float,
    @Volatile var animProgress: Float = 1f
) : ReplacementSpan() {

    enum class Kind { VIBRATE, SILENT, FOCUS }

    private val digitBounds = Rect()

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        ceil(gapPx + sizePx).toInt()

    override fun draw(
        canvas: Canvas,
        text: CharSequence?,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint
    ) {
        paint.getTextBounds("0", 0, 1, digitBounds)
        val glyphTop = y + digitBounds.exactCenterY() - sizePx * 0.5f
        when (kind) {
            Kind.VIBRATE -> IosStatusGlyphs.drawVibrate(canvas, x + gapPx, glyphTop, sizePx, paint.color, animProgress)
            Kind.SILENT -> IosStatusGlyphs.drawBellSlash(canvas, x + gapPx, glyphTop, sizePx, paint.color, animProgress)
            Kind.FOCUS -> IosStatusGlyphs.drawMoon(canvas, x + gapPx, glyphTop, sizePx, paint.color, animProgress)
        }
    }
}
