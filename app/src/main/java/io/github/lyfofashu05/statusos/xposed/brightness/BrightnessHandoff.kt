package io.github.lyfofashu05.statusos.xposed.brightness

import kotlin.math.abs

/** 使用系统最近一次确认的环境光区间，沿用 vivo 原有的明暗切换条件。 */
internal data class LightBand(val lux: Float, val lower: Int, val upper: Int) {
    val valid: Boolean get() = lux.isFinite() && lux >= 0f && lower <= lux && lux < upper

    fun crossedBy(other: LightBand): Boolean =
        valid && other.valid && other.lux != lux && (other.lux <= lower || other.lux >= upper)
}

/** 只保留一次滑动的起始时刻和最近移动时刻，不采集位置、路径或视频内容。 */
internal class DragTime {
    private var start = -1L
    private var last = -1L

    @Synchronized
    fun moved(downTime: Long, eventTime: Long) {
        start = downTime
        last = eventTime
    }

    @Synchronized
    fun current(now: Long): Long? =
        start.takeIf { it >= 0 && last >= it && now - last in 0..DELIVERY_MS }

    @Synchronized
    fun clear() {
        start = -1
        last = -1
    }

    private companion object {
        // 应用先处理移动事件，再经窗口管理和显示线程生效，最后一帧可能晚于抬手。
        const val DELIVERY_MS = 180L
    }
}

/**
 * 窗口请求和最终显示值可能经过厂商换算。用前者判别手势，用后者续接。
 * 显示线程、亮度设置观察者和锁屏通知共享状态，所有变更按同一把锁排序。
 */
internal class BrightnessHandoff {
    private class Window(
        val owner: String, val automatic: Boolean, val systemEntry: Float, val previousHold: Float
    ) {
        var preset = Float.NaN
        var previous = Float.NaN
        var gesture: Long? = null
        var choice: Float? = null
    }

    private class Hold(val value: Float, val automatic: Boolean, var band: LightBand?)

    @Volatile private var window: Window? = null
    @Volatile private var hold: Hold? = null

    val tracking: Boolean get() = window != null
    val holding: Boolean get() = hold != null

    // 部分播放器先显式写回进入前的亮度，稍后才撤销窗口覆盖。两步之间也要避免闪变。
    @Synchronized
    fun request(owner: String, raw: Float, drag: Long?): Float {
        val w = window ?: return raw
        if (drag != null || w.owner != owner || w.choice == null || raw !in 0f..1f) return raw
        // 系统原值、上段视频续接值和本次入场预设可以不同。播放器可能恢复其中任何一个。
        val restoring = abs(raw - w.systemEntry) <= ONE_STEP || abs(raw - w.previousHold) <= ONE_STEP ||
            abs(raw - w.preset) <= ONE_STEP
        return if (restoring) w.previous else raw
    }

    @Synchronized
    fun sample(
        owner: String, playing: Boolean, automatic: Boolean, raw: Float, effective: Float,
        drag: Long?, beforeWindow: Float
    ) {
        val previousHold = hold?.takeIf { it.automatic == automatic }?.value ?: Float.NaN
        hold = null
        if (owner.isEmpty() || raw !in 0f..1f || effective !in 0f..1f) {
            clear()
            return
        }
        var w = window
        if (w == null || w.owner != owner || w.automatic != automatic) {
            window = null
            if (!playing) return
            w = Window(owner, automatic, beforeWindow, previousHold)
            window = w
        }
        if (w.previous == raw) return
        if (playing && drag != null) {
            // 同一次滑动至少出现两次不同的窗口请求，单次入场预设和普通点击不算。
            if (w.gesture == drag) w.choice = effective
            w.gesture = drag
        } else {
            w.gesture = null
            w.choice = null
            w.preset = raw
        }
        w.previous = raw
    }

    @Synchronized
    fun release(automatic: Boolean, band: LightBand?): Float? {
        val w = window ?: return null
        window = null
        val selected = w.choice ?: return null
        if (w.automatic != automatic) return null
        hold = Hold(selected, automatic, band?.takeIf { it.valid })
        return selected
    }

    @Synchronized
    fun target(automatic: Boolean, original: Float, band: LightBand?): Float? {
        val h = hold ?: return null
        if (h.automatic != automatic) {
            clear()
            return null
        }
        // 无效值可能表示熄屏或等待首个感光值，必须让原显示策略处理。
        if (original !in 0f..1f) return null
        if (automatic && band != null && band.valid) {
            val anchor = h.band
            if (anchor == null) h.band = band
            else if (anchor.crossedBy(band)) {
                clear()
                return null
            }
        }
        return h.value
    }

    @Synchronized
    fun clear() {
        window = null
        hold = null
    }

    private companion object {
        // 兼容先将亮度换算为 0 到 255 整数再恢复的播放器。
        const val ONE_STEP = 1f / 255f
    }
}
