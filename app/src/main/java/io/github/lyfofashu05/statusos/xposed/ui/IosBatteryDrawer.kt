package io.github.lyfofashu05.statusos.xposed.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import io.github.lyfofashu05.statusos.model.BatteryDisplayState
import io.github.lyfofashu05.statusos.model.BatteryTone
import io.github.lyfofashu05.statusos.model.IosStatusRules
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 用矢量绘制胶囊电池和内嵌百分比。
 * 常规与省电状态用 PorterDuff.Mode.CLEAR 镂空数字，充电时按图标比例布置闪电。
 */
object IosBatteryDrawer {

    private const val BASE_TOTAL_WIDTH_DP = 25.0f
    private const val BASE_TOTAL_HEIGHT_DP = 14.0f
    // iOS 26 参考画板宽 402 pt，电池边框为 25 × 13 pt，圆角 4.3 pt。映射到 360 dp 屏幕宽约为 22.4 dp。
    private const val BASE_BODY_WIDTH_DP = 22.4f
    private const val BASE_BODY_HEIGHT_DP = 12.2f
    private const val BASE_CORNER_RADIUS_DP = 3.85f
    private const val BASE_NUB_GAP_DP = 0.75f
    private const val BASE_NUB_WIDTH_DP = 1.6f
    private const val BASE_NUB_HEIGHT_DP = 3.9f

    // 锁屏和控制中心采用广色域窗口，直接输出 Display P3 色值。普通状态栏窗口会额外转换颜色，需要预先补偿，才能让三个区域的绿色、红色和黄色保持一致。参考 sRGB 色值为 #34C759、#FF3B30、#FFCC00。
    private const val COLOR_IOS_GREEN_WIDE = 0xFF65C566.toInt()
    private const val COLOR_IOS_GREEN_STATUS_BAR = 0xFF7DC270.toInt()
    private const val COLOR_IOS_RED_WIDE = 0xFFEB4E3D.toInt()
    private const val COLOR_IOS_RED_STATUS_BAR = 0xFFD95A47.toInt()
    private const val COLOR_IOS_YELLOW_WIDE = 0xFFF7CE46.toInt()
    private const val COLOR_IOS_YELLOW_STATUS_BAR = 0xFFF0D060.toInt()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 800, false)
        fontFeatureSettings = "tnum"
        letterSpacing = 0.0f
        style = Paint.Style.FILL_AND_STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val bodyRect = RectF()
    private val nubRect = RectF()
    private val bodyPath = Path()
    private val nubPath = Path()
    private val boltPath = Path()
    private val textBounds = Rect()

    fun measureWidthPx(density: Float, scale: Float): Int =
        (BASE_TOTAL_WIDTH_DP * density * scale).roundToInt().coerceAtLeast(1)

    fun measureHeightPx(density: Float, scale: Float): Int =
        (BASE_TOTAL_HEIGHT_DP * density * scale).roundToInt().coerceAtLeast(1)

    fun resolveToneColor(tone: BatteryTone, normalColor: Int, wideColorWindow: Boolean): Int = when (tone) {
        BatteryTone.CHARGING_GREEN -> if (wideColorWindow) COLOR_IOS_GREEN_WIDE else COLOR_IOS_GREEN_STATUS_BAR
        BatteryTone.POWER_SAVE_YELLOW -> if (wideColorWindow) COLOR_IOS_YELLOW_WIDE else COLOR_IOS_YELLOW_STATUS_BAR
        BatteryTone.LOW_RED -> if (wideColorWindow) COLOR_IOS_RED_WIDE else COLOR_IOS_RED_STATUS_BAR
        BatteryTone.NORMAL -> normalColor
    }

    // 系统暗色图标约为 #313131，按明暗状态将其统一成纯黑或纯白。
    fun resolveFgColor(darkIntensity: Float, iconTint: Int): Int {
        val isDarkIcons = if (Color.alpha(iconTint) >= 16) {
            computeLuminance(iconTint) < 0.5f
        } else {
            darkIntensity >= 0.5f || computeLuminance(iconTint) < 0.5f
        }
        return if (isDarkIcons) Color.BLACK else Color.WHITE
    }

    private fun computeLuminance(color: Int): Float {
        val r = Color.red(color) / 255f
        val g = Color.green(color) / 255f
        val b = Color.blue(color) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun draw(
        canvas: Canvas,
        viewWidth: Int,
        viewHeight: Int,
        density: Float,
        scale: Float,
        state: BatteryDisplayState,
        darkIntensity: Float,
        iconTint: Int,
        wideColorWindow: Boolean = true,
        typeface: Typeface? = null
    ) {
        if (viewWidth <= 0 || viewHeight <= 0) return
        if (typeface != null && textPaint.typeface !== typeface) {
            textPaint.typeface = typeface
        }

        val unit = density * scale
        val bodyW = BASE_BODY_WIDTH_DP * unit
        val bodyH = BASE_BODY_HEIGHT_DP * unit
        val cornerR = BASE_CORNER_RADIUS_DP * unit
        val nubGap = BASE_NUB_GAP_DP * unit
        val nubW = BASE_NUB_WIDTH_DP * unit
        val nubH = BASE_NUB_HEIGHT_DP * unit

        val totalW = bodyW + nubGap + nubW
        val startX = (viewWidth - totalW) * 0.5f
        val centerY = viewHeight * 0.5f
        val bodyTop = centerY - bodyH * 0.5f

        bodyRect.set(startX, bodyTop, startX + bodyW, bodyTop + bodyH)
        bodyPath.reset()
        bodyPath.addRoundRect(bodyRect, cornerR, cornerR, Path.Direction.CW)

        val fgColor = resolveFgColor(darkIntensity, iconTint)
        val fgAlpha = Color.alpha(fgColor)
        val isDarkFg = computeLuminance(fgColor) < 0.5f

        val level = state.level.coerceIn(0, 100)
        val tone = IosStatusRules.resolveBatteryVisualTone(state)
        val activeFillColor = resolveToneColor(tone, fgColor, wideColorWindow)

        val trackColor = if (tone == BatteryTone.CHARGING_GREEN || tone == BatteryTone.LOW_RED) {
            if (isDarkFg) {
                Color.argb((fgAlpha * 0.35f).roundToInt(), Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
            } else {
                Color.argb((fgAlpha * 0.44f).roundToInt(), 96, 96, 102)
            }
        } else {
            val trackRatio = if (isDarkFg) 0.35f else 0.50f
            Color.argb((fgAlpha * trackRatio).roundToInt(), Color.red(fgColor), Color.green(fgColor), Color.blue(fgColor))
        }

        // 电池正极单独画在图层外，避免数字镂空影响它。
        val nubLeft = bodyRect.right + nubGap
        val nubTop = centerY - nubH * 0.5f
        nubRect.set(nubLeft, nubTop, nubLeft + nubW, nubTop + nubH)
        val nubR = nubW
        nubPath.reset()
        nubPath.addRoundRect(
            nubRect,
            floatArrayOf(0f, 0f, nubR, nubR, nubR, nubR, 0f, 0f),
            Path.Direction.CW
        )
        fillPaint.color = if (level >= 99) activeFillColor else trackColor
        canvas.drawPath(nubPath, fillPaint)

        // 按电池本体高度校准可见数字高度。满电时只显示 100，省去闪电。
        val showBolt = state.pluggedIn && level < 100
        val label = level.toString()
        val isThreeDigits = label.length >= 3

        val targetInkRatio = when {
            showBolt && isThreeDigits -> 0.53f
            showBolt -> 0.60f
            isThreeDigits -> 0.60f
            else -> 0.65f
        }
        val targetInkH = bodyH * targetInkRatio
        val boltW = if (showBolt) (if (isThreeDigits) 0.33f else 0.39f) * bodyH else 0f
        val boltH = if (showBolt) (if (isThreeDigits) 0.56f else 0.62f) * bodyH else 0f
        val boltGap = if (showBolt) (if (isThreeDigits) 0.055f else 0.075f) * bodyH else 0f

        textPaint.strokeWidth = (if (isThreeDigits && showBolt) 0.16f else 0.22f) * unit
        textPaint.textSize = bodyH * 0.90f
        textPaint.getTextBounds(label, 0, label.length, textBounds)
        val measuredInkH = textBounds.height().coerceAtLeast(1).toFloat()
        var calibratedSize = textPaint.textSize * (targetInkH / measuredInkH)
        textPaint.textSize = calibratedSize

        val maxContentW = bodyW * (if (showBolt && isThreeDigits) 0.84f else 0.80f)
        val rawTextW = textPaint.measureText(label)
        val maxTextW = (maxContentW - boltGap - boltW).coerceAtLeast(bodyW * 0.45f)
        if (rawTextW > maxTextW) {
            calibratedSize *= (maxTextW / rawTextW)
            textPaint.textSize = calibratedSize
        }

        textPaint.getTextBounds(label, 0, label.length, textBounds)
        val inkW = textBounds.width().toFloat().coerceAtLeast(1f)
        val textBaseline = centerY - textBounds.exactCenterY()

        val contentW = inkW + boltGap + boltW
        val contentLeft = bodyRect.centerX() - contentW * 0.5f
        val textDrawX = contentLeft - textBounds.left

        if (showBolt) {
            val bx = contentLeft + inkW + boltGap
            val by = centerY - boltH * 0.5f
            buildAppleBoltPath(boltPath, bx, by, boltW, boltH)
        }

        val useKnockout = tone == BatteryTone.NORMAL || tone == BatteryTone.POWER_SAVE_YELLOW
        val layerId = if (useKnockout) {
            canvas.saveLayer(
                bodyRect.left - 2f,
                bodyRect.top - 2f,
                bodyRect.right + 2f,
                bodyRect.bottom + 2f,
                null
            )
        } else {
            -1
        }

        try {
            // 先画胶囊底色。
            fillPaint.color = trackColor
            canvas.drawPath(bodyPath, fillPaint)

            // 将随电量变化的填充区域裁在胶囊内。
            val fillRight = bodyRect.left + bodyW * (level / 100f)
            if (level > 0) {
                canvas.save()
                canvas.clipPath(bodyPath)
                fillPaint.color = activeFillColor
                canvas.drawRect(bodyRect.left, bodyRect.top, fillRight, bodyRect.bottom, fillPaint)
                canvas.restore()
            }

            // 最后在整个胶囊上绘制百分比与充电闪电。
            canvas.save()
            canvas.clipPath(bodyPath)
            if (useKnockout) {
                textPaint.xfermode = clearXfermode
                textPaint.color = Color.BLACK
                canvas.drawText(label, textDrawX, textBaseline, textPaint)
                if (showBolt) {
                    boltPaint.xfermode = clearXfermode
                    boltPaint.color = Color.BLACK
                    canvas.drawPath(boltPath, boltPaint)
                }
            } else {
                textPaint.xfermode = null
                textPaint.color = Color.argb(fgAlpha, 255, 255, 255)
                canvas.drawText(label, textDrawX, textBaseline, textPaint)
                if (showBolt) {
                    boltPaint.xfermode = null
                    boltPaint.color = Color.argb(fgAlpha, 255, 255, 255)
                    canvas.drawPath(boltPath, boltPaint)
                }
            }
            canvas.restore()
        } finally {
            textPaint.xfermode = null
            boltPaint.xfermode = null
            if (layerId >= 0) {
                canvas.restoreToCount(layerId)
            }
        }
    }

    internal fun buildAppleBoltPath(out: Path, x: Float, y: Float, w: Float, h: Float) {
        out.reset()
        out.moveTo(x + w * 0.65f, y)
        out.lineTo(x, y + h * 0.56f)
        out.lineTo(x + w * 0.44f, y + h * 0.56f)
        out.lineTo(x + w * 0.34f, y + h)
        out.lineTo(x + w, y + h * 0.42f)
        out.lineTo(x + w * 0.55f, y + h * 0.42f)
        out.close()
    }
}
