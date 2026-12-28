package io.github.lyfofashu05.statusos.xposed.surface

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Glyph

/** 图标使用原单格的正方形画布，镂空处直接透出所在磁贴。 */
internal class ControlGlyph(kind: Glyph, private val side: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
    private val path = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        val cw = Path.Direction.CW
        when (kind) {
            Glyph.CALCULATOR -> {
                addRoundRect(34f, 27f, 66f, 73f, 6f, 6f, cw)
                addRoundRect(37.5f, 30.5f, 62.5f, 40f, 2.8f, 2.8f, cw)
                for (row in 0..2) for (column in 0..2) {
                    addCircle(41.1f + 8.9f * column, 46.7f + 9f * row, 3.3f, cw)
                }
            }
            Glyph.RECORD -> {
                addCircle(50f, 50f, 23f, cw)
                addCircle(50f, 50f, 19f, cw)
                addCircle(50f, 50f, 12.4f, cw)
            }
            Glyph.FLASHLIGHT -> {
                addRoundRect(39.5f, 27f, 60.5f, 31.5f, 2f, 2f, cw)
                moveTo(39.5f, 33.5f)
                lineTo(60.5f, 33.5f)
                cubicTo(60.5f, 40f, 55.6f, 40.5f, 55.6f, 46f)
                lineTo(55.6f, 69.5f)
                quadTo(55.6f, 73f, 52f, 73f)
                lineTo(48f, 73f)
                quadTo(44.4f, 73f, 44.4f, 69.5f)
                lineTo(44.4f, 46f)
                cubicTo(44.4f, 40.5f, 39.5f, 40f, 39.5f, 33.5f)
                close()
                addRoundRect(47f, 44.5f, 53f, 55f, 3f, 3f, cw)
                addCircle(50f, 52f, 1.7f, cw)
            }
        }
    }

    // 在该机控制中心，多孔路径无论填充还是裁剪都会被简化为外框。仅为计算器缓存一张透明度蒙版。
    private val keypad = if (kind == Glyph.CALCULATOR) {
        Bitmap.createBitmap(side, side, Bitmap.Config.ALPHA_8).also {
            val mask = Canvas(it)
            mask.scale(side / 100f, side / 100f)
            mask.drawPath(path, paint)
        }
    } else null

    override fun draw(canvas: Canvas) {
        if (keypad != null) {
            canvas.drawBitmap(keypad, null, bounds, paint)
            return
        }
        val checkpoint = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 100f, bounds.height() / 100f)
        canvas.drawPath(path, paint)
        canvas.restoreToCount(checkpoint)
    }

    override fun getIntrinsicWidth() = side
    override fun getIntrinsicHeight() = side

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun getAlpha() = paint.alpha

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Glyph preserves transparent regions")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
