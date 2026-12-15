package io.github.xkkabishou.vtios.xposed.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.view.View
import io.github.xkkabishou.vtios.model.IosStatusRules
import io.github.xkkabishou.vtios.model.NetworkDisplayState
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
    private var maxAllowedWidthPx: Int = Int.MAX_VALUE
    private var lastMeasuredWidth: Int = -1
    var onLayoutBoundsChanged: (() -> Unit)? = null

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val ratPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, 700, false)
    }

    private val barRect = RectF()
    private val ratBounds = Rect()
    private val ratSuffixBounds = Rect()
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
        dualSimStackedEnabled: Boolean
    ) {
        val changedLayout =
            scale != scaleFactor ||
                dualSimStacked != dualSimStackedEnabled
        scale = scaleFactor
        dualSimStacked = dualSimStackedEnabled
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

    /**
     * 根据 [maxWidthPx] 计算实际绘制宽度，包含与电池的间距。
     * 原子岛过宽而隐藏全部图标时返回 0f。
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
        return if (drawn > 0f) drawn + trailingGap else 0f
    }

    private fun unit(): Float = resources.displayMetrics.density * scale

    private fun designUnit(u: Float): Float = 0.122f * u

    private fun isDualStackedActive(): Boolean =
        networkState.sims.size >= 2 && dualSimStacked

    private fun slot1WidthPx(u: Float): Float = when {
        networkState.airplaneMode -> 14.8f * u
        isDualStackedActive() -> 18.0f * u
        networkState.sims.isNotEmpty() -> 17.4f * u
        else -> 0f
    }

    private fun slot2WidthPx(u: Float): Pair<Float, String?> {
        if (networkState.wifiConnected) {
            return (15.8f * u) to null
        }
        val rat = IosStatusRules.resolveVisibleRatLabel(networkState)
        if (!rat.isNullOrEmpty()) {
            return measureRatInk(rat, u) to rat
        }
        return 0f to null
    }

    // 5GA 中 A 的高度取 5G 大写字高的 74%，底边对齐。
    private fun splitRat(label: String): Pair<String, String> =
        if (label == "5GA") "5G" to "A" else label to ""

    /** 按墨迹宽度计算槽位之间的可见间距，同时记录字形边界。 */
    private fun measureRatInk(label: String, u: Float): Float {
        val (main, suffix) = splitRat(label)
        useRatMainStyle(u)
        ratPaint.getTextBounds(main, 0, main.length, ratBounds)
        if (suffix.isEmpty()) return ratBounds.width().toFloat()
        useRatSuffixStyle(u)
        ratPaint.getTextBounds(suffix, 0, suffix.length, ratSuffixBounds)
        return ratBounds.width() + RAT_SUFFIX_GAP_DP * u + ratSuffixBounds.width()
    }

    // 相同字高下系统字体偏宽，只对 5G 做横向压缩。
    private fun useRatMainStyle(u: Float) {
        ratPaint.textSize = RAT_TEXT_DP * u
        ratPaint.textScaleX = RAT_MAIN_SCALE_X
        ratPaint.letterSpacing = RAT_MAIN_LETTER_SPACING
    }

    private fun useRatSuffixStyle(u: Float) {
        ratPaint.textSize = RAT_TEXT_DP * RAT_SUFFIX_SCALE * u
        ratPaint.textScaleX = 1f
        ratPaint.letterSpacing = 0f
    }

    // Wi-Fi 间距为屏宽的 1.82%。蜂窝制式标签前后分别留 1.63% 和 1.41% 屏宽，与电池的间距计入当前视图。
    private fun leadGapPx(u: Float): Float =
        if (networkState.wifiConnected) GAP_ICON_DP * u else GAP_SIGNAL_TO_RAT_DP * u

    private fun trailingGapPx(u: Float, slot2W: Float): Float =
        if (slot2W > 0f && !networkState.wifiConnected) GAP_RAT_TO_BATTERY_DP * u else GAP_ICON_DP * u

    private fun computeDesiredWidthPx(): Int {
        val u = unit()
        val s1 = slot1WidthPx(u)
        val (s2, _) = slot2WidthPx(u)
        val gap = if (s1 > 0f && s2 > 0f) leadGapPx(u) else 0f
        val content = s1 + gap + s2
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
        val layout = IosStatusRules.resolveClusterLayout(
            signalWidthPx = s1W,
            slot2WidthPx = s2W,
            isWifiSlot2 = networkState.wifiConnected,
            normalGapPx = leadGapPx(u),
            tightGapPx = 3.5f * u,
            maxAllowedWidthPx = if (maxAllowedWidthPx == Int.MAX_VALUE) {
                Int.MAX_VALUE
            } else {
                maxAllowedWidthPx - trailingGap.roundToInt()
            }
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

        // 第二格在 Wi-Fi 的三段图形和蜂窝制式文字之间切换。
        if (layout.showSlot2 && s2W > 0f) {
            val s2Left = cursorRight - s2W
            if (networkState.wifiConnected) {
                wifiGlyph.draw(canvas, s2Left, centerY, s, networkState.wifiLevel.coerceIn(0, 3), fgColor, wifiDimColor)
            } else if (!ratLabel.isNullOrEmpty()) {
                val (main, suffix) = splitRat(ratLabel)
                // slot2WidthPx 已经通过 measureRatInk 写入两个字形边界。
                ratPaint.color = fgColor
                useRatMainStyle(u)
                // 标签略偏下，文字底边比图标底边高出屏宽的 0.27%。
                val baseline = centerY - ratBounds.exactCenterY() + RAT_BASELINE_SHIFT_DP * u
                canvas.drawText(main, s2Left - ratBounds.left, baseline, ratPaint)
                if (suffix.isNotEmpty()) {
                    useRatSuffixStyle(u)
                    val suffixLeft = s2Left + ratBounds.width() + RAT_SUFFIX_GAP_DP * u
                    canvas.drawText(suffix, suffixLeft - ratSuffixBounds.left, baseline, ratPaint)
                }
            }
            cursorRight = s2Left - layout.gapPx
        }

        // 第一格显示飞行模式或单卡、双卡蜂窝信号。
        if (layout.showSignal && s1W > 0f) {
            val s1Left = cursorRight - s1W
            if (networkState.airplaneMode) {
                airplaneGlyph.draw(canvas, s1Left, centerY, s1W, 13.0f * u, fgColor)
            } else {
                drawIosCellular(canvas, s1Left, centerY, s, fgColor, cellDimColor)
            }
        }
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
        // 根据 1206 px 宽的参考图，5G 大写字高取屏宽的 2.57%。
        const val RAT_TEXT_DP = 12.3f
        const val RAT_SUFFIX_SCALE = 0.74f
        const val RAT_SUFFIX_GAP_DP = 0.65f
        const val RAT_BASELINE_SHIFT_DP = 0.73f
        const val RAT_MAIN_SCALE_X = 0.88f
        const val RAT_MAIN_LETTER_SPACING = 0.05f
        const val GAP_ICON_DP = 6.57f
        const val GAP_SIGNAL_TO_RAT_DP = 5.87f
        const val GAP_RAT_TO_BATTERY_DP = 5.45f
        val DUAL_TOP_BAR_HEIGHTS = floatArrayOf(37.9f, 46.1f, 52.9f, 64.3f)
        val SINGLE_BAR_HEIGHTS = floatArrayOf(46.4f, 60.7f, 75.0f, 92.9f)
    }
}
