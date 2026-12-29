package io.github.lyfofashu05.statusos.xposed.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.view.View
import io.github.lyfofashu05.statusos.model.ControlCenterLeadingIcon
import io.github.lyfofashu05.statusos.model.ControlCenterRow
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import io.github.lyfofashu05.statusos.model.SimSignalState
import io.github.lyfofashu05.statusos.model.VoiceServiceType

/**
 * Expanded QS / Control Center header reusing the exact same stacked VoWiFi/VoLTE/VoNR,
 * RAT (4G/5G/5G+/5G++), signal bar, and Wi-Fi glyphs as the status bar.
 * Long carrier/SSID labels scroll smoothly (marquee) within the clipped slot width.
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

    private val carrierPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 600)
        color = Color.WHITE
    }

    private val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }

    private val voicePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
        color = Color.WHITE
        textAlign = Paint.Align.LEFT
    }

    private val ratPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
        color = Color.WHITE
    }

    private val rect = RectF()
    private val textBounds = Rect()
    private val voiceTopBounds = Rect()
    private val voiceBottomBounds = Rect()
    private val ratBounds = Rect()
    private val ratSuffixBounds = Rect()
    private var cachedRows: List<ControlCenterRow> = IosStatusRules.resolveControlCenterRows(state)
    private var marqueeStartUptimeMs: Long = 0L
    private var lastMarqueeSignature: String = ""

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = 0f
    }

    override fun updateState(state: NetworkDisplayState) {
        if (this.state == state) return
        this.state = state
        cachedRows = IosStatusRules.resolveControlCenterRows(state)
        val sig = "${state.wifiConnected}|${state.wifiSsid}|${cachedRows.joinToString(",") { it.text }}"
        if (sig != lastMarqueeSignature) {
            lastMarqueeSignature = sig
            marqueeStartUptimeMs = SystemClock.uptimeMillis()
        }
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
        marqueeStartUptimeMs = SystemClock.uptimeMillis()
        syncHorizontalOffset()
    }

    /**
     * Align leading icon to LEFT_PT using resting layout coordinates (ignoring transient animation offsets).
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
        var needsMarqueeFrame = false
        val nowMs = SystemClock.uptimeMillis()
        if (marqueeStartUptimeMs == 0L) marqueeStartUptimeMs = nowMs

        val isDualSim = cachedRows.count { it.sim != null } >= 2
        val showSeparateWifiRow = isDualSim && state.wifiConnected
        val rowPitch = if (showSeparateWifiRow) DUAL_WIFI_ROW_PITCH_PT * p else ROW_PITCH_PT * p

        if (showSeparateWifiRow) {
            val cy = height * 0.5f - rowPitch * 0.5f
            var x = 0f
            val showVpn = state.vpnActive
            val trailingW = if (showVpn) (GAP_VPN_PT + VPN_W_PT) * p else 0f
            val voiceW = drawStackedVoice(canvas, x, cy, p, VoiceServiceType.VOWIFI)
            x += voiceW + GAP_ICON_PT * p
            val s = WIFI_H_PT * p / IosWifiGlyph.GLYPH_HEIGHT_UNITS
            wifiGlyph.draw(canvas, x, cy, s, state.wifiLevel.coerceIn(0, 3), Color.WHITE, DIM_WHITE)
            x += WIFI_H_PT * WIFI_ASPECT * p + GAP_PT * p

            val label = state.wifiSsid.ifBlank { "Wi-Fi" }
            val availableW = (maxRight - x - trailingW).coerceAtLeast(0f)
            val drawn = drawMarqueeText(canvas, label, x, cy, availableW, p, nowMs)
            if (drawn.overflowed) needsMarqueeFrame = true
            x += drawn.usedWidth
            if (showVpn) {
                x += GAP_VPN_PT * p
                drawBadge(canvas, x, cy, "VPN", VPN_W_PT, VPN_H_PT, VPN_TEXT_PT, VPN_STROKE_PT, p)
            }
        }

        cachedRows.forEachIndexed { i, row ->
            val cy = if (showSeparateWifiRow) {
                height * 0.5f + (i + 0.5f) * rowPitch
            } else {
                height * 0.5f + i * rowPitch
            }
            var x = 0f
            val showVpn = !showSeparateWifiRow && i == 0 && state.vpnActive
            val trailingW = if (showVpn) (GAP_VPN_PT + VPN_W_PT) * p else 0f

            if (!showSeparateWifiRow && !isDualSim && i == 0 && state.wifiConnected) {
                val voiceW = drawStackedVoice(canvas, x, cy, p, VoiceServiceType.VOWIFI)
                x += voiceW + GAP_ICON_PT * p
                val s = WIFI_H_PT * p / IosWifiGlyph.GLYPH_HEIGHT_UNITS
                wifiGlyph.draw(canvas, x, cy, s, state.wifiLevel.coerceIn(0, 3), Color.WHITE, DIM_WHITE)
                x += WIFI_H_PT * WIFI_ASPECT * p + GAP_PT * p

                val label = state.wifiSsid.ifBlank { "Wi-Fi" }
                val availableW = (maxRight - x - trailingW).coerceAtLeast(0f)
                val drawn = drawMarqueeText(canvas, label, x, cy, availableW, p, nowMs)
                if (drawn.overflowed) needsMarqueeFrame = true
                x += drawn.usedWidth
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
                        val inSvc = IosStatusRules.isSimEffectivelyInService(sim)
                        if (state.mobileDataEnabled && inSvc && sim.voiceService != VoiceServiceType.NONE) {
                            val voiceW = drawStackedVoice(canvas, x, cy, p, sim.voiceService)
                            x += voiceW + GAP_ICON_PT * p
                        }
                        val rat = sim.ratLabel.takeIf { state.mobileDataEnabled && inSvc }.orEmpty()
                        if (rat.isNotEmpty()) {
                            val ratW = drawRatLabel(canvas, rat, x, cy, p)
                            x += ratW + GAP_RAT_BARS_PT * p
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

            val availableW = (maxRight - x - trailingW).coerceAtLeast(0f)
            val drawn = drawMarqueeText(canvas, row.text, x, cy, availableW, p, nowMs)
            if (drawn.overflowed) needsMarqueeFrame = true
            x += drawn.usedWidth

            if (showVpn) {
                x += GAP_VPN_PT * p
                drawBadge(canvas, x, cy, "VPN", VPN_W_PT, VPN_H_PT, VPN_TEXT_PT, VPN_STROKE_PT, p)
            }
        }
        if (state.focusOn) {
            val size = MOON_PT * p
            val right = (MOON_RIGHT_PT - LEFT_PT) * p
            val cy = height * 0.5f + ROW_PITCH_PT * p
            IosStatusGlyphs.drawMoon(canvas, right - size, cy - size * 0.5f, size, Color.WHITE)
        }
        if (needsMarqueeFrame && isAttachedToWindow && visibility == VISIBLE) {
            postInvalidateOnAnimation()
        }
    }

    private data class MarqueeResult(val usedWidth: Float, val overflowed: Boolean)

    private fun drawMarqueeText(
        canvas: Canvas,
        text: String,
        left: Float,
        cy: Float,
        availableW: Float,
        p: Float,
        nowMs: Long
    ): MarqueeResult {
        if (text.isEmpty() || availableW <= 0f) return MarqueeResult(0f, false)
        carrierPaint.textSize = CARRIER_TEXT_PT * p
        carrierPaint.getTextBounds(text, 0, text.length, textBounds)
        val textW = textBounds.width().toFloat()
        val baseline = cy - textBounds.exactCenterY()
        if (textW <= availableW) {
            canvas.drawText(text, left - textBounds.left, baseline, carrierPaint)
            return MarqueeResult(textW, false)
        }
        val gap = MARQUEE_GAP_PT * p
        val cycleDist = textW + gap
        val speedPxPerMs = MARQUEE_SPEED_PT_PER_SEC * p / 1000f
        val scrollMs = (cycleDist / speedPxPerMs).toLong().coerceAtLeast(1L)
        val totalCycleMs = MARQUEE_PAUSE_MS + scrollMs
        val elapsed = (nowMs - marqueeStartUptimeMs).coerceAtLeast(0L) % totalCycleMs
        val offset = if (elapsed <= MARQUEE_PAUSE_MS) {
            0f
        } else {
            (elapsed - MARQUEE_PAUSE_MS) * speedPxPerMs
        }

        val halfH = ROW_PITCH_PT * p * 0.55f
        canvas.save()
        canvas.clipRect(left, cy - halfH, left + availableW, cy + halfH)
        canvas.drawText(text, left - textBounds.left - offset, baseline, carrierPaint)
        canvas.drawText(text, left - textBounds.left - offset + cycleDist, baseline, carrierPaint)
        canvas.restore()
        return MarqueeResult(availableW, true)
    }

    /** Draw exact status-bar-style stacked Vo/WiFi, Vo/LTE, or Vo/NR (strictly left-aligned, no box). */
    private fun drawStackedVoice(
        canvas: Canvas,
        left: Float,
        cy: Float,
        p: Float,
        voice: VoiceServiceType
    ): Float {
        val topLabel = "Vo"
        val bottomLabel = when (voice) {
            VoiceServiceType.VOWIFI -> "WiFi"
            VoiceServiceType.VONR -> "NR"
            else -> "LTE"
        }
        voicePaint.textSize = VOICE_TOP_PT * p
        voicePaint.getTextBounds(topLabel, 0, topLabel.length, voiceTopBounds)
        voicePaint.textSize = VOICE_BOTTOM_PT * p
        voicePaint.getTextBounds(bottomLabel, 0, bottomLabel.length, voiceBottomBounds)

        val topH = voiceTopBounds.height().toFloat()
        val bottomH = voiceBottomBounds.height().toFloat()
        val gap = STACK_GAP_PT * p
        val blockTop = cy - (topH + gap + bottomH) * 0.5f

        val topBaseline = blockTop - voiceTopBounds.top
        val bottomBaseline = blockTop + topH + gap - voiceBottomBounds.top

        voicePaint.textSize = VOICE_TOP_PT * p
        canvas.drawText(topLabel, left - voiceTopBounds.left, topBaseline, voicePaint)
        voicePaint.textSize = VOICE_BOTTOM_PT * p
        canvas.drawText(bottomLabel, left - voiceBottomBounds.left, bottomBaseline, voicePaint)
        return maxOf(voiceTopBounds.width(), voiceBottomBounds.width()).toFloat()
    }

    /** Draw RAT label (4G, 4G+, 5G, 5G+, 5G++, 3G, E) matching status bar typography. */
    private fun drawRatLabel(canvas: Canvas, label: String, left: Float, cy: Float, p: Float): Float {
        val (main, suffix) = IosStatusRules.splitRatLabel(label)
        ratPaint.textSize = RAT_TEXT_PT * p
        ratPaint.textScaleX = 1.0f
        ratPaint.letterSpacing = 0.0f
        ratPaint.getTextBounds(main, 0, main.length, ratBounds)
        val baseline = cy - ratBounds.exactCenterY() + RAT_BASELINE_SHIFT_PT * p
        canvas.drawText(main, left - ratBounds.left, baseline, ratPaint)
        if (suffix.isEmpty()) return ratBounds.width().toFloat()

        val scaleFactor = if (suffix == "++") RAT_DOUBLE_PLUS_SCALE else RAT_SUFFIX_SCALE
        ratPaint.textSize = RAT_TEXT_PT * scaleFactor * p
        ratPaint.textScaleX = if (suffix == "++") 0.88f else 1f
        ratPaint.letterSpacing = if (suffix == "++") -0.06f else 0f
        ratPaint.getTextBounds(suffix, 0, suffix.length, ratSuffixBounds)
        val isPlus = suffix.startsWith("+")
        val gap = (if (isPlus) RAT_PLUS_GAP_PT else RAT_SUFFIX_GAP_PT) * p
        val suffixLeft = left + ratBounds.width() + gap
        val suffixBaseline = if (isPlus) {
            cy - ratSuffixBounds.exactCenterY() - RAT_PLUS_RISE_PT * p
        } else {
            baseline
        }
        canvas.drawText(suffix, suffixLeft - ratSuffixBounds.left, suffixBaseline, ratPaint)
        return ratBounds.width() + gap + ratSuffixBounds.width()
    }

    // Four bottom-aligned signal bars matching the status bar geometry.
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
        const val DUAL_WIFI_ROW_PITCH_PT = 17.5f

        const val BARS_W_PT = 19.2f
        const val BAR_W_PT = 3.2f
        const val BAR_RADIUS_PT = 1.0f
        val BAR_HEIGHTS_PT = floatArrayOf(4.6f, 7.0f, 9.6f, 12.0f)

        const val AIRPLANE_W_PT = 15.4f
        const val AIRPLANE_H_PT = 13.5f

        const val GAP_BARS_BADGE_PT = 5.3f
        const val GAP_RAT_BARS_PT = 4.6f
        const val GAP_ICON_PT = 5.0f
        const val GAP_PT = 5.7f
        const val GAP_VPN_PT = 5.2f

        const val VOICE_TOP_PT = 7.2f
        const val VOICE_BOTTOM_PT = 7.0f
        const val STACK_GAP_PT = 1.15f

        const val RAT_TEXT_PT = 14.0f
        const val RAT_SUFFIX_SCALE = 0.72f
        const val RAT_DOUBLE_PLUS_SCALE = 0.60f
        const val RAT_SUFFIX_GAP_PT = 0.65f
        const val RAT_PLUS_GAP_PT = 0.35f
        const val RAT_PLUS_RISE_PT = 1.6f
        const val RAT_BASELINE_SHIFT_PT = 0.55f

        const val BADGE_W_PT = 22.7f
        const val BADGE_H_PT = 12.2f
        const val BADGE_TEXT_PT = 8.5f
        const val BADGE_STROKE_PT = 1.0f
        const val BADGE_RADIUS_PT = 3.0f

        const val VPN_W_PT = 28.8f
        const val VPN_H_PT = 14.0f
        const val VPN_TEXT_PT = 9.5f
        const val VPN_STROKE_PT = 1.2f

        const val MOON_PT = 11.7f
        const val MOON_RIGHT_PT = 358.2f

        const val CARRIER_TEXT_PT = 14.0f
        const val WIFI_H_PT = 12.2f
        const val WIFI_ASPECT = IosWifiGlyph.GLYPH_WIDTH_UNITS / IosWifiGlyph.GLYPH_HEIGHT_UNITS

        const val MARQUEE_PAUSE_MS = 1200L
        const val MARQUEE_SPEED_PT_PER_SEC = 28f
        const val MARQUEE_GAP_PT = 28f

        val DIM_WHITE = Color.argb(89, 255, 255, 255)
        const val CLS_SPLIT_QS_STATUS_BAR = "com.vivo.systemui.splitQsStatusBar.VivoSplitQsStatusBarContainer"
    }
}
