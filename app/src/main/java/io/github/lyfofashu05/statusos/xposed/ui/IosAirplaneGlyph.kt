package io.github.lyfofashu05.statusos.xposed.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** 状态栏网络区与控制中心顶部共用同一套飞行模式图形。 */
class IosAirplaneGlyph {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()

    fun draw(canvas: Canvas, x: Float, centerY: Float, w: Float, h: Float, color: Int) {
        val top = centerY - h * 0.5f
        path.reset()
        path.moveTo(x + w * 0.98f, top + h * 0.50f)
        path.lineTo(x + w * 0.72f, top + h * 0.40f)
        path.lineTo(x + w * 0.42f, top + h * 0.04f)
        path.lineTo(x + w * 0.30f, top + h * 0.04f)
        path.lineTo(x + w * 0.46f, top + h * 0.40f)
        path.lineTo(x + w * 0.18f, top + h * 0.42f)
        path.lineTo(x + w * 0.06f, top + h * 0.24f)
        path.lineTo(x, top + h * 0.24f)
        path.lineTo(x + w * 0.07f, top + h * 0.50f)
        path.lineTo(x, top + h * 0.76f)
        path.lineTo(x + w * 0.06f, top + h * 0.76f)
        path.lineTo(x + w * 0.18f, top + h * 0.58f)
        path.lineTo(x + w * 0.46f, top + h * 0.60f)
        path.lineTo(x + w * 0.30f, top + h * 0.96f)
        path.lineTo(x + w * 0.42f, top + h * 0.96f)
        path.lineTo(x + w * 0.72f, top + h * 0.60f)
        path.close()

        paint.color = color
        canvas.drawPath(path, paint)
    }
}
