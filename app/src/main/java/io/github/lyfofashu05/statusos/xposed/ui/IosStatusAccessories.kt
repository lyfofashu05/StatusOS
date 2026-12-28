package io.github.lyfofashu05.statusos.xposed.ui

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.text.style.ReplacementSpan
import kotlin.math.ceil

/** 在正方形内绘制时间旁的月亮或静音铃铛。 */
object IosStatusGlyphs {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val cut = Path()
    private val slashPath = Path()
    private val rect = RectF()
    private val matrix = Matrix()

    /**
     * 月亮轮廓按状态栏尺寸拟合，墨迹占满以 left、top 为起点、边长为 size 的方框。
     */
    fun drawMoon(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        path.reset()
        path.addCircle(left + size * 0.520f, top + size * 0.480f, size * 0.520f, Path.Direction.CW)
        cut.reset()
        cut.addCircle(left + size * 0.775f, top + size * 0.220f, size * 0.440f, Path.Direction.CW)
        path.op(cut, Path.Op.DIFFERENCE)
        paint.color = color
        canvas.drawPath(path, paint)
    }

    /** 铃铛由圆顶、对称钟身、圆角底边和独立铃舌组成，带有镂空间隙的斜线与水平线成 45°。 */
    fun drawBellSlash(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        val s = size
        path.reset()

        // 合并圆顶、对称钟身与底沿，底边位于高度的 79%。
        path.moveTo(left + s * 0.50f, top + s * 0.015f)
        path.cubicTo(left + s * 0.57f, top + s * 0.015f, left + s * 0.60f, top + s * 0.065f, left + s * 0.605f, top + s * 0.115f)
        path.cubicTo(left + s * 0.745f, top + s * 0.155f, left + s * 0.795f, top + s * 0.29f, left + s * 0.80f, top + s * 0.47f)
        path.cubicTo(left + s * 0.805f, top + s * 0.61f, left + s * 0.865f, top + s * 0.665f, left + s * 0.92f, top + s * 0.715f)
        path.cubicTo(left + s * 0.955f, top + s * 0.745f, left + s * 0.94f, top + s * 0.79f, left + s * 0.88f, top + s * 0.79f)
        path.lineTo(left + s * 0.12f, top + s * 0.79f)
        path.cubicTo(left + s * 0.06f, top + s * 0.79f, left + s * 0.045f, top + s * 0.745f, left + s * 0.08f, top + s * 0.715f)
        path.cubicTo(left + s * 0.135f, top + s * 0.665f, left + s * 0.195f, top + s * 0.61f, left + s * 0.20f, top + s * 0.47f)
        path.cubicTo(left + s * 0.205f, top + s * 0.29f, left + s * 0.255f, top + s * 0.155f, left + s * 0.395f, top + s * 0.115f)
        path.cubicTo(left + s * 0.40f, top + s * 0.065f, left + s * 0.43f, top + s * 0.015f, left + s * 0.50f, top + s * 0.015f)
        path.close()

        // 下半圆铃舌与钟身之间留出边长 6.5% 的间隔。
        val clapperR = s * 0.135f
        val clapperTop = top + s * 0.855f
        rect.set(left + s * 0.50f - clapperR, clapperTop - clapperR, left + s * 0.50f + clapperR, clapperTop + clapperR)
        path.moveTo(left + s * 0.50f + clapperR, clapperTop)
        path.arcTo(rect, 0f, 180f, false)
        path.close()

        // 沿 45° 对角线挖出空隙，再并入圆头斜线。
        buildRoundedSlash(cut, left + s * 0.51f, top + s * 0.50f, s * 1.24f, s * 0.21f)
        path.op(cut, Path.Op.DIFFERENCE)
        buildRoundedSlash(slashPath, left + s * 0.51f, top + s * 0.50f, s * 1.22f, s * 0.082f)
        path.op(slashPath, Path.Op.UNION)

        paint.color = color
        canvas.drawPath(path, paint)
    }

    /**
     * Draw a bold rounded smartphone body flanked by symmetrical vibration wave arcs.
     * Matches the visual weight and bounding box of [drawMoon] and [drawBellSlash].
     */
    fun drawVibrate(canvas: Canvas, left: Float, top: Float, size: Float, color: Int) {
        val s = size
        paint.color = color
        // Solid phone silhouette centered inside the icon square.
        rect.set(left + s * 0.30f, top + s * 0.14f, left + s * 0.70f, top + s * 0.86f)
        canvas.drawRoundRect(rect, s * 0.085f, s * 0.085f, paint)

        // Two symmetrical curved vibration lines on each side.
        wavePaint.strokeWidth = s * 0.075f
        wavePaint.color = color
        val cy = top + s * 0.50f
        // Inner arcs.
        rect.set(left + s * 0.14f, cy - s * 0.24f, left + s * 0.36f, cy + s * 0.24f)
        canvas.drawArc(rect, 130f, 100f, false, wavePaint)
        rect.set(left + s * 0.64f, cy - s * 0.24f, left + s * 0.86f, cy + s * 0.24f)
        canvas.drawArc(rect, -50f, 100f, false, wavePaint)
        // Outer shorter arcs.
        rect.set(left + s * 0.02f, cy - s * 0.17f, left + s * 0.20f, cy + s * 0.17f)
        canvas.drawArc(rect, 130f, 100f, false, wavePaint)
        rect.set(left + s * 0.80f, cy - s * 0.17f, left + s * 0.98f, cy + s * 0.17f)
        canvas.drawArc(rect, -50f, 100f, false, wavePaint)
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
 * Icon rendered inline with the clock text so both center/align together.
 */
class IosStatusAccessorySpan(
    val kind: Kind,
    private val gapPx: Float,
    private val sizePx: Float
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
            Kind.VIBRATE -> IosStatusGlyphs.drawVibrate(canvas, x + gapPx, glyphTop, sizePx, paint.color)
            Kind.SILENT -> IosStatusGlyphs.drawBellSlash(canvas, x + gapPx, glyphTop, sizePx, paint.color)
            Kind.FOCUS -> IosStatusGlyphs.drawMoon(canvas, x + gapPx, glyphTop, sizePx, paint.color)
        }
    }
}
