package io.github.lyfofashu05.statusos.model

/** 简洁音量条的液位和图标规则。圆形端点由滑块本身的宽度决定。 */
object SurfaceDesign {
    /** 进度来自原生滑块的逐帧动画，不假设媒体、闹钟和蓝牙使用相同的档数。 */
    fun fillFraction(progress: Int, maximum: Int): Float {
        require(maximum > 0)
        return progress.coerceIn(0, maximum).toFloat() / maximum
    }

    enum class Glyph { SPEAKER, MUTED, HEADSET, RINGER, ALARM, CALL }

    fun glyph(stream: Int, muted: Boolean, bluetooth: Boolean, level: Float): Glyph = when {
        muted || level <= 0f -> Glyph.MUTED
        bluetooth -> Glyph.HEADSET
        stream == 0 || stream == 6 -> Glyph.CALL
        stream == 2 || stream == 5 -> Glyph.RINGER
        stream == 4 -> Glyph.ALARM
        else -> Glyph.SPEAKER
    }

    fun waves(level: Float): Int = when {
        level <= 0f -> 0
        level < 1f / 3f -> 1
        level < 2f / 3f -> 2
        else -> 3
    }

    // 细条不保留图标，使用系统当前宽度自然淡出，避免按键中途反向时跳变。
    fun symbolAlpha(widthDp: Float) = ((widthDp - 14f) / 14f).coerceIn(0f, 1f)
}
