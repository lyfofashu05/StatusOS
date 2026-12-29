package io.github.lyfofashu05.statusos.xposed.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.view.View
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import kotlin.math.roundToInt

/**
 * 在系统界面 system_icons 容器内、电池左侧绘制网络区。
 * 第一格显示单卡信号、双卡信号或飞行模式，第二格在 Wi-Fi 与蜂窝网络制式之间切换。
 */
class IosNetworkClusterView(context: Context) : View(context), NetworkStateView {

    private var networkState = NetworkDisplayState()
    private var fgColor: Int = Color.WHITE
    private var scale: Float = 1.0f
    private var dualSimStacked: Boolean = true
    private var showVolteVonr: Boolean = true
    private var showNetworkSpeed: Boolean = true
    private var maxAllowedWidthPx: Int = Int.MAX_VALUE
    private var stockIconsWidthPx: Float = 0f
    private var lastMeasuredWidth: Int = -1
    var onLayoutBoundsChanged: (() -> Unit)? = null
    var lastStockSlotRightInCluster: Float = -1f
        private set

    fun updateStockIconsWidthPx(widthPx: Float) {
        val clamped = widthPx.coerceAtLeast(0f)
        if (kotlin.math.abs(stockIconsWidthPx - clamped) >= 0.5f) {
            stockIconsWidthPx = clamped
            requestLayout()
            invalidate()
        }
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ratPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
    }

    private val badgePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.LEFT
    }

    private val speedValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.CENTER
    }

    private val speedUnitPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = StatusBarFont.get(context, 700)
        fontFeatureSettings = "tnum"
        textAlign = Paint.Align.CENTER
    }

    private fun syncTypefaces() {
        val tf = StatusBarFont.get(context, 700)
        if (ratPaint.typeface !== tf) ratPaint.typeface = tf
        if (badgePaint.typeface !== tf) badgePaint.typeface = tf
        if (speedValuePaint.typeface !== tf) speedValuePaint.typeface = tf
        if (speedUnitPaint.typeface !== tf) speedUnitPaint.typeface = tf
    }

    private val barRect = RectF()
    private val ratBounds = Rect()
    private val ratSuffixBounds = Rect()
    private val badgeTopBounds = Rect()
    private val badgeBottomBounds = Rect()
    private val speedTopBounds = Rect()
    private val speedBottomBounds = Rect()
    private val airplaneGlyph = IosAirplaneGlyph()
    private val wifiGlyph = IosWifiGlyph()

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun updateState(state: NetworkDisplayState) {
        if (networkState == state) return
        networkState = state
        val nextW = computeDesiredWidthPx()
        if (nextW != lastMeasuredWidth) {
            requestLayout()
        }
        invalidate()
    }

    fun updateStyle(
        scaleFactor: Float,
        dualSimStackedEnabled: Boolean,
        volteVonrEnabled: Boolean = showVolteVonr,
        networkSpeedEnabled: Boolean = showNetworkSpeed
    ) {
        syncTypefaces()
        val changedLayout =
            scale != scaleFactor ||
                dualSimStacked != dualSimStackedEnabled ||
                showVolteVonr != volteVonrEnabled ||
                showNetworkSpeed != networkSpeedEnabled
        scale = scaleFactor
        dualSimStacked = dualSimStackedEnabled
        showVolteVonr = volteVonrEnabled
        showNetworkSpeed = networkSpeedEnabled
        if (changedLayout) {
            requestLayout()
        }
        invalidate()
    }

    fun updateDarkTint(darkIntensity: Float, iconTint: Int) {
        val resolved = IosBatteryDrawer.resolveFgColor(darkIntensity, iconTint)
        if (fgColor != resolved) {
            fgColor = resolved
            invalidate()
        }
    }

    fun updateMaxAllowedWidth(maxWidthPx: Int) {
        val clamped = maxWidthPx.coerceAtLeast(0)
        if (maxAllowedWidthPx != clamped) {
            maxAllowedWidthPx = clamped
            invalidate()
        }
    }

    private fun activeVoiceService(): io.github.lyfofashu05.statusos.model.VoiceServiceType {
        if (!showVolteVonr) return io.github.lyfofashu05.statusos.model.VoiceServiceType.NONE
        return IosStatusRules.resolveVisibleVoiceService(networkState)
    }

    private fun activeSpeedPair(): Pair<String, String>? {
        if (!showNetworkSpeed || networkState.networkSpeedBytesPerSec < 0L) return null
        return IosStatusRules.formatNetworkSpeed(networkState.networkSpeedBytesPerSec)
    }

    private fun voiceBadgeWidthPx(u: Float, voice: io.github.lyfofashu05.statusos.model.VoiceServiceType): Float {
        if (voice == io.github.lyfofashu05.statusos.model.VoiceServiceType.NONE) return 0f
        val bottomLabel = when (voice) {
            io.github.lyfofashu05.statusos.model.VoiceServiceType.VOWIFI -> "WiFi"
            io.github.lyfofashu05.statusos.model.VoiceServiceType.VONR -> "NR"
            else -> "LTE"
        }
        badgePaint.textSize = VOICE_TOP_DP * u
        badgePaint.getTextBounds("Vo", 0, 2, badgeTopBounds)
        badgePaint.textSize = VOICE_BOTTOM_DP * u
        badgePaint.getTextBounds(bottomLabel, 0, bottomLabel.length, badgeBottomBounds)
        return maxOf(badgeTopBounds.width(), badgeBottomBounds.width()).toFloat()
    }

    private fun speedWidthPx(u: Float, pair: Pair<String, String>?): Float {
        if (pair == null) return 0f
        speedValuePaint.textSize = SPEED_VALUE_DP * u
        speedUnitPaint.textSize = SPEED_UNIT_DP * u
        speedValuePaint.getTextBounds(pair.first, 0, pair.first.length, speedTopBounds)
        speedUnitPaint.getTextBounds(pair.second, 0, pair.second.length, speedBottomBounds)
        return maxOf(speedTopBounds.width(), speedBottomBounds.width()).toFloat()
    }

    /**
     * Compute actual drawn width within [maxWidthPx], including the trailing gap to the battery.
     * Drops extra indicators cleanly when an expanding island narrows the space:
     * speed drops first -> VoLTE/VoNR drops second -> slot2/signal handled by resolveClusterLayout.
     */
    fun resolveDrawnWidthPx(maxWidthPx: Int = maxAllowedWidthPx): Float {
        if (maxWidthPx <= 0) return 0f
        val u = unit()
        val s1W = slot1WidthPx(u)
        val (s2W, _) = slot2WidthPx(u)
        val trailingGap = trailingGapPx(u, s2W)
        val contentBudget = if (maxWidthPx == Int.MAX_VALUE) {
            Int.MAX_VALUE
        } else {
            maxWidthPx - trailingGap.roundToInt()
        }
        val layout = IosStatusRules.resolveClusterLayout(
            signalWidthPx = s1W,
            slot2WidthPx = s2W,
            isWifiSlot2 = networkState.wifiConnected,
            normalGapPx = leadGapPx(u),
            tightGapPx = 3.5f * u,
            maxAllowedWidthPx = contentBudget
        )
        var drawn = 0f
        if (layout.showSignal && s1W > 0f) drawn += s1W
        if (layout.showSlot2 && s2W > 0f) {
            if (drawn > 0f) drawn += layout.gapPx
            drawn += s2W
        }
        val voice = activeVoiceService()
        val voiceW = voiceBadgeWidthPx(u, voice)
        if (voiceW > 0f) {
            val need = (if (drawn > 0f) GAP_EXTRA_DP * u else 0f) + voiceW
            if (drawn + need <= contentBudget + 1f) {
                drawn += need
            }
        }
        if (stockIconsWidthPx > 0f) {
            val need = (if (drawn > 0f) GAP_EXTRA_DP * u else 0f) + stockIconsWidthPx
            if (drawn + need <= contentBudget + 1f) {
                drawn += need
            }
        }
        val speedW = speedWidthPx(u, activeSpeedPair())
        if (speedW > 0f) {
            val need = (if (drawn > 0f) GAP_EXTRA_DP * u else 0f) + speedW
            if (drawn + need <= contentBudget + 1f) {
                drawn += need
            }
        }
        return if (drawn > 0f) drawn + trailingGap else 0f
    }

    private fun unit(): Float = resources.displayMetrics.density * scale

    private fun designUnit(u: Float): Float = 0.135f * u

    private fun isDualStackedActive(): Boolean =
        networkState.sims.size >= 2 && dualSimStacked

    private fun slot1WidthPx(u: Float): Float = when {
        networkState.airplaneMode -> 16.4f * u
        isDualStackedActive() -> 19.9f * u
        networkState.sims.isNotEmpty() -> 19.2f * u
        else -> 0f
    }

    private fun slot2WidthPx(u: Float): Pair<Float, String?> {
        if (networkState.wifiConnected) {
            return (17.5f * u) to null
        }
        val rat = IosStatusRules.resolveVisibleRatLabel(networkState)
        if (!rat.isNullOrEmpty()) {
            return measureRatInk(rat, u) to rat
        }
        return 0f to null
    }

    /** Measure visible ink width for RAT text + optional superscript suffix (+, ++, A). */
    private fun measureRatInk(label: String, u: Float): Float {
        val (main, suffix) = IosStatusRules.splitRatLabel(label)
        useRatMainStyle(u)
        ratPaint.getTextBounds(main, 0, main.length, ratBounds)
        if (suffix.isEmpty()) return ratBounds.width().toFloat()
        useRatSuffixStyle(u, suffix)
        ratPaint.getTextBounds(suffix, 0, suffix.length, ratSuffixBounds)
        val gap = if (suffix.startsWith("+")) RAT_PLUS_GAP_DP * u else RAT_SUFFIX_GAP_DP * u
        return ratBounds.width() + gap + ratSuffixBounds.width()
    }

    private fun useRatMainStyle(u: Float) {
        ratPaint.textSize = RAT_TEXT_DP * u
        ratPaint.textScaleX = RAT_MAIN_SCALE_X
        ratPaint.letterSpacing = RAT_MAIN_LETTER_SPACING
    }

    private fun useRatSuffixStyle(u: Float, suffix: String) {
        val scaleFactor = if (suffix == "++") RAT_DOUBLE_PLUS_SCALE else RAT_SUFFIX_SCALE
        ratPaint.textSize = RAT_TEXT_DP * scaleFactor * u
        ratPaint.textScaleX = if (suffix == "++") 0.88f else 1f
        ratPaint.letterSpacing = if (suffix == "++") -0.06f else 0f
    }

    private fun leadGapPx(u: Float): Float =
        if (networkState.wifiConnected) GAP_ICON_DP * u else GAP_SIGNAL_TO_RAT_DP * u

    private fun trailingGapPx(u: Float, slot2W: Float): Float =
        if (slot2W > 0f && !networkState.wifiConnected) GAP_RAT_TO_BATTERY_DP * u else GAP_ICON_DP * u

    private fun computeDesiredWidthPx(): Int {
        val u = unit()
        val s1 = slot1WidthPx(u)
        val (s2, _) = slot2WidthPx(u)
        val gap = if (s1 > 0f && s2 > 0f) leadGapPx(u) else 0f
        var content = s1 + gap + s2
        val voiceW = voiceBadgeWidthPx(u, activeVoiceService())
        if (voiceW > 0f) {
            content += (if (content > 0f) GAP_EXTRA_DP * u else 0f) + voiceW
        }
        if (stockIconsWidthPx > 0f) {
            content += (if (content > 0f) GAP_EXTRA_DP * u else 0f) + stockIconsWidthPx
        }
        val speedW = speedWidthPx(u, activeSpeedPair())
        if (speedW > 0f) {
            content += (if (content > 0f) GAP_EXTRA_DP * u else 0f) + speedW
        }
        return if (content > 0f) (content + trailingGapPx(u, s2)).roundToInt() else 0
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desiredW = computeDesiredWidthPx()
        lastMeasuredWidth = desiredW
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            (20f * unit()).roundToInt()
        } else {
            MeasureSpec.getSize(heightMeasureSpec)
        }
        setMeasuredDimension(desiredW, h)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) {
            onLayoutBoundsChanged?.invoke()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || maxAllowedWidthPx <= 0) return

        val u = unit()
        val s = designUnit(u)
        val centerY = height * 0.5f
        val s1W = slot1WidthPx(u)
        val (s2W, ratLabel) = slot2WidthPx(u)
        val trailingGap = trailingGapPx(u, s2W)
        val contentBudget = if (maxAllowedWidthPx == Int.MAX_VALUE) {
            Int.MAX_VALUE
        } else {
            maxAllowedWidthPx - trailingGap.roundToInt()
        }
        val layout = IosStatusRules.resolveClusterLayout(
            signalWidthPx = s1W,
            slot2WidthPx = s2W,
            isWifiSlot2 = networkState.wifiConnected,
            normalGapPx = leadGapPx(u),
            tightGapPx = 3.5f * u,
            maxAllowedWidthPx = contentBudget
        )

        val fgAlpha = Color.alpha(fgColor)
        val cellDimColor = Color.argb(
            (fgAlpha * 0.25f).roundToInt(),
            Color.red(fgColor),
            Color.green(fgColor),
            Color.blue(fgColor)
        )
        val wifiDimColor = Color.argb(
            (fgAlpha * 0.30f).roundToInt(),
            Color.red(fgColor),
            Color.green(fgColor),
            Color.blue(fgColor)
        )

        var cursorRight = width - trailingGap
        var usedWidth = 0f

        // Slot 2: Wi-Fi glyph or cellular RAT label (4G, 4G+, 4G++, 5G, 5G+, 5G++, 3G, E).
        if (layout.showSlot2 && s2W > 0f) {
            val s2Left = cursorRight - s2W
            if (networkState.wifiConnected) {
                wifiGlyph.draw(canvas, s2Left, centerY, s, networkState.wifiLevel.coerceIn(0, 3), fgColor, wifiDimColor)
            } else if (!ratLabel.isNullOrEmpty()) {
                val (main, suffix) = IosStatusRules.splitRatLabel(ratLabel)
                ratPaint.color = fgColor
                useRatMainStyle(u)
                val baseline = centerY - ratBounds.exactCenterY() + RAT_BASELINE_SHIFT_DP * u
                canvas.drawText(main, s2Left - ratBounds.left, baseline, ratPaint)
                if (suffix.isNotEmpty()) {
                    useRatSuffixStyle(u, suffix)
                    val isPlus = suffix.startsWith("+")
                    val gap = if (isPlus) RAT_PLUS_GAP_DP * u else RAT_SUFFIX_GAP_DP * u
                    val suffixLeft = s2Left + ratBounds.width() + gap
                    val suffixBaseline = if (isPlus) {
                        centerY - ratSuffixBounds.exactCenterY() - RAT_PLUS_RISE_DP * u
                    } else {
                        baseline
                    }
                    canvas.drawText(suffix, suffixLeft - ratSuffixBounds.left, suffixBaseline, ratPaint)
                }
            }
            cursorRight = s2Left - layout.gapPx
            usedWidth += s2W + layout.gapPx
        }

        // Slot 1: airplane glyph or single/dual-SIM cellular bars.
        if (layout.showSignal && s1W > 0f) {
            val s1Left = cursorRight - s1W
            if (networkState.airplaneMode) {
                airplaneGlyph.draw(canvas, s1Left, centerY, s1W, 13.0f * u, fgColor)
            } else {
                drawIosCellular(canvas, s1Left, centerY, s, fgColor, cellDimColor)
            }
            cursorRight = s1Left
            usedWidth += s1W
        }

        // Optional VoLTE / VoNR stacked badge immediately left of signal bars.
        val voice = activeVoiceService()
        val voiceW = voiceBadgeWidthPx(u, voice)
        if (voiceW > 0f) {
            val gap = if (usedWidth > 0f) GAP_EXTRA_DP * u else 0f
            if (usedWidth + gap + voiceW <= contentBudget + 1f) {
                cursorRight -= gap
                val voiceLeft = cursorRight - voiceW
                drawVoiceBadge(canvas, voiceLeft, voiceW, centerY, u, voice)
                cursorRight = voiceLeft
                usedWidth += gap + voiceW
            }
        }

        // Reserved slot for visible stock icons (BT, headset, hotspot, rotate, alarm, etc.)
        // placed cleanly between VoLTE/VoNR/VoWiFi and network speed.
        if (stockIconsWidthPx > 0f) {
            val gap = if (usedWidth > 0f) GAP_EXTRA_DP * u else 0f
            if (usedWidth + gap + stockIconsWidthPx <= contentBudget + 1f) {
                cursorRight -= gap
                lastStockSlotRightInCluster = cursorRight
                cursorRight -= stockIconsWidthPx
                usedWidth += gap + stockIconsWidthPx
            } else {
                lastStockSlotRightInCluster = -1f
            }
        } else {
            lastStockSlotRightInCluster = -1f
        }

        // Optional compact 2-line network speed indicator at the far left of the cluster.
        val speedPair = activeSpeedPair()
        val speedW = speedWidthPx(u, speedPair)
        if (speedPair != null && speedW > 0f) {
            val gap = if (usedWidth > 0f) GAP_EXTRA_DP * u else 0f
            if (usedWidth + gap + speedW <= contentBudget + 1f) {
                cursorRight -= gap
                drawNetworkSpeed(canvas, cursorRight, speedW, centerY, u, speedPair)
            }
        }
    }

    /**
     * Draw Vo/LTE or Vo/NR strictly left-aligned on the exact same vertical ink edge
     * so V aligns straight above L (or N, etc.), vertically centered to match signal bars.
     */
    private fun drawVoiceBadge(
        canvas: Canvas,
        left: Float,
        badgeWidth: Float,
        centerY: Float,
        u: Float,
        voice: io.github.lyfofashu05.statusos.model.VoiceServiceType
    ) {
        val topLabel = "Vo"
        val bottomLabel = when (voice) {
            io.github.lyfofashu05.statusos.model.VoiceServiceType.VOWIFI -> "WiFi"
            io.github.lyfofashu05.statusos.model.VoiceServiceType.VONR -> "NR"
            else -> "LTE"
        }
        badgePaint.color = fgColor

        badgePaint.textSize = VOICE_TOP_DP * u
        badgePaint.getTextBounds(topLabel, 0, topLabel.length, badgeTopBounds)
        badgePaint.textSize = VOICE_BOTTOM_DP * u
        badgePaint.getTextBounds(bottomLabel, 0, bottomLabel.length, badgeBottomBounds)

        val topH = badgeTopBounds.height().toFloat()
        val bottomH = badgeBottomBounds.height().toFloat()
        val gap = STACK_GAP_DP * u
        val blockTop = centerY - (topH + gap + bottomH) * 0.5f

        val topBaseline = blockTop - badgeTopBounds.top
        val bottomBaseline = blockTop + topH + gap - badgeBottomBounds.top

        badgePaint.textSize = VOICE_TOP_DP * u
        canvas.drawText(topLabel, left - badgeTopBounds.left, topBaseline, badgePaint)
        badgePaint.textSize = VOICE_BOTTOM_DP * u
        canvas.drawText(bottomLabel, left - badgeBottomBounds.left, bottomBaseline, badgePaint)
    }

    /**
     * Draw compact 2-line network speed with unit centered directly beneath the value,
     * optically matched to the height of the signal bars and VoLTE/VoNR badge.
     */
    private fun drawNetworkSpeed(
        canvas: Canvas,
        right: Float,
        speedWidth: Float,
        centerY: Float,
        u: Float,
        pair: Pair<String, String>
    ) {
        val cx = right - speedWidth * 0.5f
        speedValuePaint.color = fgColor
        speedUnitPaint.color = fgColor

        speedValuePaint.textSize = SPEED_VALUE_DP * u
        speedValuePaint.getTextBounds(pair.first, 0, pair.first.length, speedTopBounds)
        speedUnitPaint.textSize = SPEED_UNIT_DP * u
        speedUnitPaint.getTextBounds(pair.second, 0, pair.second.length, speedBottomBounds)

        val topH = speedTopBounds.height().toFloat()
        val bottomH = speedBottomBounds.height().toFloat()
        val gap = STACK_GAP_DP * u
        val blockTop = centerY - (topH + gap + bottomH) * 0.5f

        val topBaseline = blockTop - speedTopBounds.top
        val bottomBaseline = blockTop + topH + gap - speedBottomBounds.top

        canvas.drawText(pair.first, cx, topBaseline, speedValuePaint)
        canvas.drawText(pair.second, cx, bottomBaseline, speedUnitPaint)
    }

    private fun drawIosCellular(
        canvas: Canvas,
        startX: Float,
        centerY: Float,
        s: Float,
        activeColor: Int,
        dimColor: Int
    ) {
        val ordered = IosStatusRules.orderSimsForIos(networkState.sims)

        if (ordered.size >= 2 && dualSimStacked) {
            val primary = ordered[0]
            val secondary = ordered[1]
            val primaryLvl = if (IosStatusRules.isSimEffectivelyInService(primary)) primary.level.coerceIn(0, 4) else 0
            val secondaryLvl = if (IosStatusRules.isSimEffectivelyInService(secondary)) secondary.level.coerceIn(0, 4) else 0

            val barW = 27f * s
            val pitch = 40.3f * s
            val cornerR = 12.69f * s
            val blockH = 103.3f * s
            val blockTop = centerY - blockH * 0.5f
            val topRowBottom = blockTop + 64.3f * s
            val dotTop = topRowBottom + 10.0f * s
            val dotH = 29f * s

            for (i in 0 until 4) {
                val left = startX + i * pitch
                val right = left + barW

                barPaint.color = if (i < primaryLvl) activeColor else dimColor
                barRect.set(left, topRowBottom - DUAL_TOP_BAR_HEIGHTS[i] * s, right, topRowBottom)
                canvas.drawRoundRect(barRect, cornerR, cornerR, barPaint)

                barPaint.color = if (i < secondaryLvl) activeColor else dimColor
                barRect.set(left, dotTop, right, dotTop + dotH)
                canvas.drawRoundRect(barRect, cornerR, cornerR, barPaint)
            }
        } else {
            val primary = ordered.firstOrNull() ?: return
            val lvl = if (IosStatusRules.isSimEffectivelyInService(primary)) primary.level.coerceIn(0, 4) else 0
            val barW = 25f * s
            val pitch = 39.3f * s
            val cornerR = 11.75f * s
            val bottom = centerY + 46.5f * s

            for (i in 0 until 4) {
                val left = startX + i * pitch
                barPaint.color = if (i < lvl) activeColor else dimColor
                barRect.set(left, bottom - SINGLE_BAR_HEIGHTS[i] * s, left + barW, bottom)
                canvas.drawRoundRect(barRect, cornerR, cornerR, barPaint)
            }
        }
    }

    private companion object {
        const val RAT_TEXT_DP = 14.0f
        const val RAT_SUFFIX_SCALE = 0.72f
        const val RAT_DOUBLE_PLUS_SCALE = 0.60f
        const val RAT_SUFFIX_GAP_DP = 0.65f
        const val RAT_PLUS_GAP_DP = 0.35f
        const val RAT_PLUS_RISE_DP = 1.6f
        const val RAT_BASELINE_SHIFT_DP = 0.55f
        const val RAT_MAIN_SCALE_X = 1.0f
        const val RAT_MAIN_LETTER_SPACING = 0.0f
        const val VOICE_TOP_DP = 7.2f
        const val VOICE_BOTTOM_DP = 7.0f
        const val SPEED_VALUE_DP = 7.8f
        const val SPEED_UNIT_DP = 6.2f
        const val STACK_GAP_DP = 1.15f
        const val GAP_EXTRA_DP = 5.0f
        const val GAP_ICON_DP = 5.8f
        const val GAP_SIGNAL_TO_RAT_DP = 5.0f
        const val GAP_RAT_TO_BATTERY_DP = 5.2f
        val DUAL_TOP_BAR_HEIGHTS = floatArrayOf(37.9f, 46.1f, 52.9f, 64.3f)
        val SINGLE_BAR_HEIGHTS = floatArrayOf(46.4f, 60.7f, 75.0f, 92.9f)
    }
}
