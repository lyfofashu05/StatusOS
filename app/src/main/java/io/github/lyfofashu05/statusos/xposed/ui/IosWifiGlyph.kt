package io.github.lyfofashu05.statusos.xposed.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 在 129.6 × 96.77 的设计框内绘制三段 Wi-Fi 图形，信号从弱到强依次点亮底部扇形、内弧和外弧。
 */
class IosWifiGlyph {

    private val wedgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val wedgePath = Path()
    private val arcRect = RectF()

    fun draw(
        canvas: Canvas,
        slotLeft: Float,
        centerY: Float,
        s: Float,
        level: Int,
        activeColor: Int,
        dimColor: Int
    ) {
        val y0 = centerY - GLYPH_HEIGHT_UNITS * s * 0.5f
        val cx = slotLeft + 64.81f * s
        val cy = y0 + 93.52f * s

        // 第一段绘制圆角扇形。
        wedgePath.reset()
        wedgePath.moveTo(slotLeft + 47.8f * s, y0 + 79.0f * s)
        wedgePath.cubicTo(
            slotLeft + 52.5f * s, y0 + 69.2f * s,
            slotLeft + 77.1f * s, y0 + 69.2f * s,
            slotLeft + 81.8f * s, y0 + 79.0f * s
        )
        wedgePath.cubicTo(
            slotLeft + 78.2f * s, y0 + 86.2f * s,
            slotLeft + 69.5f * s, y0 + 95.6f * s,
            slotLeft + 64.8f * s, y0 + 95.8f * s
        )
        wedgePath.cubicTo(
            slotLeft + 60.1f * s, y0 + 95.6f * s,
            slotLeft + 51.4f * s, y0 + 86.2f * s,
            slotLeft + 47.8f * s, y0 + 79.0f * s
        )
        wedgePath.close()

        wedgePaint.color = if (level >= 1) activeColor else dimColor
        canvas.drawPath(wedgePath, wedgePaint)

        // 第二段绘制内弧。
        val innerR = 50.05f * s
        arcPaint.strokeWidth = 17.79f * s
        arcPaint.color = if (level >= 2) activeColor else dimColor
        arcRect.set(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        canvas.drawArc(arcRect, -129.6f, 79.2f, false, arcPaint)

        // 第三段绘制外弧。
        val outerR = 83.84f * s
        arcPaint.strokeWidth = 16.90f * s
        arcPaint.color = if (level >= 3) activeColor else dimColor
        arcRect.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)
        canvas.drawArc(arcRect, -131.7f, 83.4f, false, arcPaint)
    }

    companion object {
        const val GLYPH_WIDTH_UNITS = 129.6f
        const val GLYPH_HEIGHT_UNITS = 96.77f
    }
}
