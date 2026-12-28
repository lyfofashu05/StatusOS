package io.github.lyfofashu05.statusos.xposed.surface

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import io.github.lyfofashu05.statusos.model.SurfaceDesign
import io.github.lyfofashu05.statusos.model.SurfaceDesign.Glyph
import kotlin.math.min
import kotlin.math.roundToInt

/** 复用原生材质和轮廓。液位经过图标时分别绘制深浅两半，避免图标消失。 */
internal class VolumePainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    fun draw(canvas: Canvas, width: Float, height: Float, density: Float,
             fraction: Float, glyph: Glyph, single: Boolean, expand: Boolean) {
        val level = height * (1f - fraction)
        paint.style = Paint.Style.FILL
        paint.color = 0x55202731
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.color = Color.WHITE
        canvas.drawRect(0f, level, width, height, paint)
        if (single) return
        val alpha = SurfaceDesign.symbolAlpha(width / density)
        if (alpha == 0f) return
        val unit = min(density, width / 32f)
        val center = width * .5f
        val y = height - 19f * unit
        val save = canvas.save()
        try {
            if (expand) {
                paint.color = if (level < 15f * unit) 0xff48484a.toInt() else Color.WHITE
                paint.alpha = (155 * alpha).roundToInt()
                for (i in -1..1) canvas.drawCircle(center + i * 4f * unit, 15f * unit, unit, paint)
            }
            canvas.translate(center, y)
            canvas.scale(unit, unit)
            val cutoff = (level - y) / unit
            if (cutoff > -12f) symbol(canvas, glyph, fraction, alpha, true, cutoff)
            if (cutoff < 12f) symbol(canvas, glyph, fraction, alpha, false, cutoff)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private fun symbol(canvas: Canvas, glyph: Glyph, fraction: Float, alpha: Float,
                       light: Boolean, cutoff: Float) {
        val mark = canvas.save()
        if (light) canvas.clipRect(-14f, -12f, 14f, cutoff)
        else canvas.clipRect(-14f, cutoff, 14f, 12f)
        paint.color = if (light) Color.WHITE else 0xff48484a.toInt()
        paint.alpha = (alpha * if (light) 235 else 198).roundToInt()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.65f
        path.rewind()
        when (glyph) {
            Glyph.SPEAKER, Glyph.MUTED -> {
                path.moveTo(-8f, -2.9f)
                path.lineTo(-5.4f, -2.9f)
                path.lineTo(-1.2f, -6.3f)
                path.quadTo(.1f, -7.3f, .1f, -5.7f)
                path.lineTo(.1f, 5.7f)
                path.quadTo(.1f, 7.3f, -1.2f, 6.3f)
                path.lineTo(-5.4f, 2.9f)
                path.lineTo(-8f, 2.9f)
                path.quadTo(-9f, 2.9f, -9f, 1.8f)
                path.lineTo(-9f, -1.8f)
                path.quadTo(-9f, -2.9f, -8f, -2.9f)
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
                paint.style = Paint.Style.STROKE
                if (glyph == Glyph.MUTED) {
                    canvas.drawLine(3.2f, -2.5f, 8.2f, 2.5f, paint)
                    canvas.drawLine(3.2f, 2.5f, 8.2f, -2.5f, paint)
                } else {
                    for (i in 0 until SurfaceDesign.waves(fraction)) {
                        val r = 3.6f + i * 2.9f
                        canvas.drawArc(-r, -r, r, r, -39f, 78f, false, paint)
                    }
                }
            }
            Glyph.HEADSET -> {
                canvas.drawArc(-7f, -7f, 7f, 7f, 180f, 180f, false, paint)
                paint.style = Paint.Style.FILL
                canvas.drawRoundRect(-7.8f, -1f, -3.3f, 6.5f, 1.8f, 1.8f, paint)
                canvas.drawRoundRect(3.3f, -1f, 7.8f, 6.5f, 1.8f, 1.8f, paint)
            }
            Glyph.RINGER -> {
                path.moveTo(-6.5f, 4f)
                path.cubicTo(-3f, -.5f, -6.5f, -6f, 0f, -6f)
                path.cubicTo(6.5f, -6f, 3f, -.5f, 6.5f, 4f)
                path.close()
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
                canvas.drawCircle(0f, -6f, 1.4f, paint)
                canvas.drawArc(-2f, 3.5f, 2f, 7.5f, 0f, 180f, true, paint)
            }
            Glyph.ALARM -> {
                canvas.drawCircle(0f, 0f, 6.1f, paint)
                canvas.drawLine(0f, -3.4f, 0f, 0f, paint)
                canvas.drawLine(0f, 0f, 2.8f, 1.5f, paint)
                for (side in -1..1 step 2) {
                    canvas.drawLine(4.6f * side, -7.5f, 7.4f * side, -5f, paint)
                    canvas.drawLine(4f * side, 5f, 5.5f * side, 7f, paint)
                }
            }
            Glyph.CALL -> {
                path.moveTo(-7f, -7f)
                path.cubicTo(-10f, -4f, -2f, 8.5f, 6f, 7.5f)
                path.quadTo(8f, 7f, 8f, 4f)
                path.lineTo(3f, 1.6f)
                path.lineTo(1f, 3.4f)
                path.quadTo(-2f, 2f, -3.8f, -1.5f)
                path.lineTo(-2f, -3.4f)
                path.lineTo(-4.6f, -8f)
                path.close()
                paint.style = Paint.Style.FILL
                canvas.drawPath(path, paint)
            }
        }
        canvas.restoreToCount(mark)
    }
}
