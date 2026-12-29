package io.github.lyfofashu05.statusos.xposed.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import io.github.lyfofashu05.statusos.model.ControlCenterLeadingIcon
import io.github.lyfofashu05.statusos.model.ControlCenterRow
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import io.github.lyfofashu05.statusos.model.SimSignalState

/**
 * 控制中心左侧每张卡占一行，依次绘制信号、卡标签和运营商，首行再显示 Wi-Fi 和 VPN 标记。
 * 按 402 pt 宽的参考画板缩放，第一行在视图内居中，第二行下移 [ROW_PITCH_PT]，父容器需要允许越界绘制。
 */
class IosControlCenterHeaderView(context: Context) : View(context), NetworkStateView {

    private var state = NetworkDisplayState()
    private val wifiGlyph = IosWifiGlyph()
    private val airplaneGlyph = IosAirplaneGlyph()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }

    private val carrierPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = StatusBarFont.get(context, 500)
        color = Color.WHITE
    }

    private val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = StatusBarFont.get(context, 600)
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    private val rect = RectF()
    private val textBounds = Rect()
    private var cachedRows: List<ControlCenterRow> = IosStatusRules.resolveControlCenterRows(state)

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = 0f
    }

    override fun updateState(state: NetworkDisplayState) {
        if (this.state == state) return
        this.state = state
        cachedRows = IosStatusRules.resolveControlCenterRows(state)
        invalidate()
    }

    private fun pt(): Float {
        val dm = resources.displayMetrics
        return minOf(dm.widthPixels, dm.heightPixels) / IOS_CANVAS_WIDTH_PT
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = ((TEXT_RIGHT_LIMIT_PT - LEFT_PT) * pt()).toInt()
        setMeasuredDimension(
            resolveSize(desiredW, widthMeasureSpec),
            MeasureSpec.getSize(heightMeasureSpec)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        syncHorizontalOffset()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        syncHorizontalOffset()
    }

    /**
     * 左侧首图标按祖先视图的布局坐标对齐到 LEFT_PT。
     * 忽略下拉、位置复位等动画产生的临时 translationX，避免旋转后偏移量停留在屏幕外。
     */
    fun syncHorizontalOffset() {
        val dm = resources.displayMetrics
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
            dm.widthPixels > dm.heightPixels
        ) {
            if (translationX != 0f) translationX = 0f
            return
        }
        if (width <= 0) return
        var restingLeft = left
        var p = parent
        var qsHost: View? = null
        while (p is View) {
            if (p.javaClass.name == CLS_SPLIT_QS_STATUS_BAR) {
                qsHost = p
                break
            }
            restingLeft += p.left
            p = p.parent
        }
        // 旋转后的首帧可能已切换到竖屏参数，容器仍使用横屏宽度。等两者一致后再排版。
        val host = qsHost
        if (host != null && host.width > 0 && host.height > 0 && host.width > host.height) {
            return
        }
        val targetTx = LEFT_PT * pt() - restingLeft
        if (kotlin.math.abs(targetTx - translationX) >= 0.5f) {
            translationX = targetTx
        }
        if (alpha < 1f) alpha = 1f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = pt()
        val maxRight = (TEXT_RIGHT_LIMIT_PT - LEFT_PT) * p
        val reserveAirplaneSlot = cachedRows.any { it.leadingIcon == ControlCenterLeadingIcon.AIRPLANE }
        cachedRows.forEachIndexed { i, row ->
            val cy = height * 0.5f + i * ROW_PITCH_PT * p
            var x = 0f
            val showVpn = i == 0 && state.vpnActive
            val trailingW = if (showVpn) (GAP_VPN_PT + VPN_W_PT) * p else 0f

            if (i == 0 && state.wifiConnected) {
                val s = WIFI_H_PT * p / IosWifiGlyph.GLYPH_HEIGHT_UNITS
                wifiGlyph.draw(canvas, x, cy, s, state.wifiLevel.coerceIn(0, 3), Color.WHITE, DIM_WHITE)
                x += (WIFI_H_PT * WIFI_ASPECT + GAP_PT) * p
                drawBadge(canvas, x, cy, "VoWiFi", VOWIFI_W_PT, BADGE_H_PT, BADGE_TEXT_PT, BADGE_STROKE_PT, p)
                x += (VOWIFI_W_PT + GAP_PT) * p

                val label = state.wifiSsid.ifBlank { "Wi-Fi" }
                carrierPaint.textSize = CARRIER_TEXT_PT * p
                val text = TextUtils.ellipsize(
                    label, carrierPaint, (maxRight - x - trailingW).coerceAtLeast(0f), TextUtils.TruncateAt.END
                ).toString()
                carrierPaint.getTextBounds(text, 0, text.length, textBounds)
                canvas.drawText(text, x - textBounds.left, cy - textBounds.exactCenterY(), carrierPaint)
                x += textBounds.width()
                if (showVpn) {
                    x += GAP_VPN_PT * p
                    drawBadge(canvas, x, cy, "VPN", VPN_W_PT, VPN_H_PT, VPN_TEXT_PT, VPN_STROKE_PT, p)
                }
                return@forEachIndexed
            }

            when (row.leadingIcon) {
                ControlCenterLeadingIcon.SIGNAL_BARS -> {
                    val sim = row.sim
                    if (sim != null) {
                        val rat = sim.ratLabel.takeIf { state.mobileDataEnabled && IosStatusRules.isSimEffectivelyInService(sim) }.orEmpty()
                        if (rat.isNotEmpty()) {
                            carrierPaint.textSize = QS_RAT_TEXT_PT * p
                            carrierPaint.getTextBounds(rat, 0, rat.length, textBounds)
                            canvas.drawText(rat, x - textBounds.left, cy - textBounds.exactCenterY(), carrierPaint)
                            x += textBounds.width() + GAP_RAT_BARS_PT * p
                        }
                        drawBars(canvas, x, cy, sim, p)
                        x += (BARS_W_PT + GAP_BARS_BADGE_PT) * p
                    }
                }
                ControlCenterLeadingIcon.AIRPLANE -> {
                    airplaneGlyph.draw(canvas, x, cy, AIRPLANE_W_PT * p, AIRPLANE_H_PT * p, Color.WHITE)
                    x += (AIRPLANE_W_PT + GAP_BARS_BADGE_PT) * p
                }
                ControlCenterLeadingIcon.NONE -> {
                    if (reserveAirplaneSlot) {
                        x += (AIRPLANE_W_PT + GAP_BARS_BADGE_PT) * p
                    }
                }
            }
            if (row.badge != null) {
                drawBadge(canvas, x, cy, row.badge, BADGE_W_PT, BADGE_H_PT, BADGE_TEXT_PT, BADGE_STROKE_PT, p)
                x += (BADGE_W_PT + GAP_PT) * p
            }

            carrierPaint.textSize = CARRIER_TEXT_PT * p
            val text = TextUtils.ellipsize(
                row.text, carrierPaint, (maxRight - x - trailingW).coerceAtLeast(0f), TextUtils.TruncateAt.END
            ).toString()
            carrierPaint.getTextBounds(text, 0, text.length, textBounds)
            canvas.drawText(text, x - textBounds.left, cy - textBounds.exactCenterY(), carrierPaint)
            x += textBounds.width()

            if (showVpn) {
                x += GAP_VPN_PT * p
                drawBadge(canvas, x, cy, "VPN", VPN_W_PT, VPN_H_PT, VPN_TEXT_PT, VPN_STROKE_PT, p)
            }
        }
        if (state.focusOn) {
            // 第二行的专注模式月亮与电池右缘对齐。
            val size = MOON_PT * p
            val right = (MOON_RIGHT_PT - LEFT_PT) * p
            val cy = height * 0.5f + ROW_PITCH_PT * p
            IosStatusGlyphs.drawMoon(canvas, right - size, cy - size * 0.5f, size, Color.WHITE)
        }
    }

    // 四根信号柱底部对齐，每根宽 3.2 pt，高依次为 4.6、7、9.6、12 pt，总宽 19.2 pt。
    private fun drawBars(canvas: Canvas, left: Float, cy: Float, sim: SimSignalState, p: Float) {
        val level = if (IosStatusRules.isSimEffectivelyInService(sim)) sim.level.coerceIn(0, 4) else 0
        val barW = BAR_W_PT * p
        val pitch = (BARS_W_PT - BAR_W_PT) / 3f * p
        val bottom = cy + BAR_HEIGHTS_PT.last() * 0.5f * p
        val r = BAR_RADIUS_PT * p
        for (i in 0 until 4) {
            val l = left + i * pitch
            fillPaint.color = if (i < level) Color.WHITE else DIM_WHITE
            rect.set(l, bottom - BAR_HEIGHTS_PT[i] * p, l + barW, bottom)
            canvas.drawRoundRect(rect, r, r, fillPaint)
        }
    }

    private fun drawBadge(
        canvas: Canvas,
        left: Float,
        cy: Float,
        label: String,
        wPt: Float,
        hPt: Float,
        textPt: Float,
        strokePt: Float,
        p: Float
    ) {
        val half = strokePt * p * 0.5f
        rect.set(left + half, cy - hPt * p * 0.5f + half, left + wPt * p - half, cy + hPt * p * 0.5f - half)
        strokePaint.strokeWidth = strokePt * p
        val r = BADGE_RADIUS_PT * p
        canvas.drawRoundRect(rect, r, r, strokePaint)
        badgePaint.textSize = textPt * p
        val fm = badgePaint.fontMetrics
        canvas.drawText(label, rect.centerX(), cy - (fm.ascent + fm.descent) * 0.5f, badgePaint)
    }

    private companion object {
        const val IOS_CANVAS_WIDTH_PT = 402f
        const val LEFT_PT = 44.1f
        const val TEXT_RIGHT_LIMIT_PT = 266f
        const val ROW_PITCH_PT = 21.8f

        const val BARS_W_PT = 19.2f
        const val BAR_W_PT = 3.2f
        const val BAR_RADIUS_PT = 1.0f
        val BAR_HEIGHTS_PT = floatArrayOf(4.6f, 7.0f, 9.6f, 12.0f)

        const val AIRPLANE_W_PT = 15.4f
        const val AIRPLANE_H_PT = 13.5f

        const val GAP_BARS_BADGE_PT = 5.3f
        const val GAP_RAT_BARS_PT = 4.6f
        const val GAP_PT = 5.7f
        const val GAP_VPN_PT = 5.2f

        const val BADGE_W_PT = 22.7f
        const val VOWIFI_W_PT = 38.0f
        const val BADGE_H_PT = 12.2f
        const val BADGE_TEXT_PT = 8.5f
        const val BADGE_STROKE_PT = 1.0f
        const val BADGE_RADIUS_PT = 3.0f
        const val QS_RAT_TEXT_PT = 13.5f

        const val VPN_W_PT = 28.8f
        const val VPN_H_PT = 14.0f
        const val VPN_TEXT_PT = 9.5f
        const val VPN_STROKE_PT = 1.2f

        const val MOON_PT = 11.7f
        const val MOON_RIGHT_PT = 358.2f

        const val CARRIER_TEXT_PT = 15f
        const val WIFI_H_PT = 12.2f
        const val WIFI_ASPECT = IosWifiGlyph.GLYPH_WIDTH_UNITS / IosWifiGlyph.GLYPH_HEIGHT_UNITS

        val DIM_WHITE = Color.argb(89, 255, 255, 255)
        const val CLS_SPLIT_QS_STATUS_BAR = "com.vivo.systemui.splitQsStatusBar.VivoSplitQsStatusBarContainer"
    }
}
