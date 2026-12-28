package io.github.lyfofashu05.statusos.xposed.ui

import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import io.github.lyfofashu05.statusos.model.BatteryDisplayState
import io.github.lyfofashu05.statusos.model.BatteryTone
import io.github.lyfofashu05.statusos.model.IosStatusRules
import kotlin.math.ceil

/**
 * 在 SPLIT_QS 电池视图中靠右绘制旋转锁、百分比和电池。
 * 402 pt 画板上的电池为 27 × 14 pt，正极为 1.32 × 5 pt，间隔 1 pt。
 * 百分比与电池相距 6.2 pt，旋转锁与文字相距 5.2 pt。
 */
object IosControlCenterRenderer {

    private const val IOS_CANVAS_WIDTH_PT = 402f
    private const val BODY_W_PT = 27f
    private const val BODY_H_PT = 14f
    private const val BODY_RADIUS_PT = 4.6f
    private const val NUB_GAP_PT = 1f
    private const val NUB_W_PT = 1.32f
    private const val NUB_H_PT = 5f
    private const val TEXT_PT = 15f
    private const val GAP_TEXT_BODY_PT = 6.2f
    private const val GAP_LOCK_TEXT_PT = 5.0f
    private const val LOCK_W_PT = 13.0f
    private const val LOCK_H_PT = 12.0f
    private const val BOLT_W_PT = 8.8f
    private const val BOLT_H_PT = 13.2f
    private const val BOLT_ROUND_STROKE_PT = 0.55f
    private const val BOLT_KNOCKOUT_PT = 1.2f

    private val TRANSLUCENT_WHITE = Color.argb(102, 255, 255, 255)

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 500, false)
        color = Color.WHITE
        fontFeatureSettings = "tnum"
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL_AND_STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }
    private val bodyPath = Path()
    private val boltPath = Path()
    private val rect = RectF()
    private val textBounds = Rect()

    private fun pt(res: Resources): Float = res.displayMetrics.widthPixels / IOS_CANVAS_WIDTH_PT

    /** 始终预留 100% 和旋转锁的宽度，避免状态变化触发重新排版。 */
    fun groupWidthPx(res: Resources): Int {
        val p = pt(res)
        textPaint.textSize = TEXT_PT * p
        val w = (LOCK_W_PT + GAP_LOCK_TEXT_PT + GAP_TEXT_BODY_PT + BODY_W_PT + NUB_GAP_PT + NUB_W_PT) * p +
            textPaint.measureText("100%")
        return ceil(w).toInt()
    }

    fun draw(
        canvas: Canvas,
        viewWidth: Int,
        viewHeight: Int,
        res: Resources,
        state: BatteryDisplayState,
        rotationLocked: Boolean,
        typeface: Typeface? = null
    ) {
        if (typeface != null && textPaint.typeface !== typeface) {
            textPaint.typeface = typeface
        }
        val p = pt(res)
        val cy = viewHeight * 0.5f
        val level = state.level.coerceIn(0, 100)

        val fillColor = IosBatteryDrawer.resolveToneColor(
            IosStatusRules.resolveBatteryVisualTone(state),
            Color.WHITE,
            wideColorWindow = true
        )
        val nubRight = viewWidth.toFloat()
        val bodyRight = nubRight - (NUB_W_PT + NUB_GAP_PT) * p
        val bodyLeft = bodyRight - BODY_W_PT * p
        // 用独立图层让闪电周围的镂空透出控制中心底色。
        val layer = canvas.saveLayer(bodyLeft - 2f * p, 0f, nubRight, viewHeight.toFloat(), null)

        // 正极平时半透明，满电时填实。
        fillPaint.color = if (level >= 99) fillColor else TRANSLUCENT_WHITE
        rect.set(nubRight - NUB_W_PT * p, cy - NUB_H_PT * p * 0.5f, nubRight, cy + NUB_H_PT * p * 0.5f)
        canvas.drawRoundRect(rect, NUB_W_PT * p, NUB_W_PT * p, fillPaint)

        // 半透明外壳同时作为裁剪边界，电量从边缘开始填充。
        fillPaint.color = TRANSLUCENT_WHITE
        rect.set(bodyLeft, cy - BODY_H_PT * p * 0.5f, bodyRight, cy + BODY_H_PT * p * 0.5f)
        val r = BODY_RADIUS_PT * p
        canvas.drawRoundRect(rect, r, r, fillPaint)
        bodyPath.reset()
        bodyPath.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(bodyPath)
        fillPaint.color = fillColor
        canvas.drawRect(bodyLeft, rect.top, bodyLeft + BODY_W_PT * p * level / 100f, rect.bottom, fillPaint)
        canvas.restore()

        if (state.pluggedIn) {
            IosBatteryDrawer.buildAppleBoltPath(
                boltPath, rect.centerX() - BOLT_W_PT * p * 0.5f, cy - BOLT_H_PT * p * 0.5f, BOLT_W_PT * p, BOLT_H_PT * p
            )
            clearPaint.strokeWidth = (BOLT_ROUND_STROKE_PT + BOLT_KNOCKOUT_PT * 2f) * p
            canvas.drawPath(boltPath, clearPaint)
            boltPaint.strokeWidth = BOLT_ROUND_STROKE_PT * p
            canvas.drawPath(boltPath, boltPaint)
        }
        canvas.restoreToCount(layer)

        // 百分比靠电池左侧右对齐。
        textPaint.textSize = TEXT_PT * p
        val label = "$level%"
        // 按可见字形测距，距电池 6.2 pt，距旋转锁 5.2 pt。
        textPaint.getTextBounds(label, 0, label.length, textBounds)
        val inkRight = bodyLeft - GAP_TEXT_BODY_PT * p
        val inkLeft = inkRight - textBounds.width()
        canvas.drawText(label, inkLeft - textBounds.left, cy - textBounds.exactCenterY(), textPaint)

        if (rotationLocked) drawRotationLock(canvas, inkLeft - GAP_LOCK_TEXT_PT * p - LOCK_W_PT * p, cy, p)
    }

    // 旋转锁由开口环形箭头和挂锁组成。
    private fun drawRotationLock(canvas: Canvas, left: Float, cy: Float, p: Float) {
        // 圆环可见高度为 11.8 pt，箭头扩展至 12.7 pt 槽位的右边缘。
        val radius = (LOCK_H_PT - 1.4f) * 0.5f * p
        val cx = left + (LOCK_W_PT - 6.1f) * p
        strokePaint.strokeWidth = 1.4f * p
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(rect, 20f, 300f, false, strokePaint)
        // 箭头接在圆弧终点 320° 处。
        val ax = cx + radius * 0.766f
        val ay = cy - radius * 0.643f
        boltPath.reset()
        boltPath.moveTo(ax + 2.2f * p, ay - 0.6f * p)
        boltPath.lineTo(ax - 0.6f * p, ay - 1.8f * p)
        boltPath.lineTo(ax + 0.2f * p, ay + 1.6f * p)
        boltPath.close()
        fillPaint.color = Color.WHITE
        canvas.drawPath(boltPath, fillPaint)
        // 绘制锁身和锁梁。
        rect.set(cx - 2.3f * p, cy - 0.6f * p, cx + 2.3f * p, cy + 2.8f * p)
        canvas.drawRoundRect(rect, 0.8f * p, 0.8f * p, fillPaint)
        strokePaint.strokeWidth = 1.1f * p
        rect.set(cx - 1.4f * p, cy - 2.6f * p, cx + 1.4f * p, cy + 0.2f * p)
        canvas.drawArc(rect, 180f, 180f, false, strokePaint)
    }
}
