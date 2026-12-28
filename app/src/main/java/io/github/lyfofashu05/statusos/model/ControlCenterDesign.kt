package io.github.lyfofashu05.statusos.model

import kotlin.math.roundToInt

/** 独立控制中心的外观规则。几何以插件实际单格为基准，不能把含文字的高度当成直径。 */
internal object ControlCenterDesign {
    enum class Role { BUTTON, CONNECT, MEDIA, SOUND, PANEL, BRIGHTNESS, VOLUME }
    enum class Glyph { FLASHLIGHT, CALCULATOR, RECORD }

    const val SUN = 0xFFFFC400.toInt()
    const val RAYS = 0xFFFFD94A.toInt()
    const val AUDIO = 0xFF00BDE5.toInt()
    private const val BLUE = 0xFF168FFF.toInt()
    private const val RED = 0xFFFF5D63.toInt()

    fun role(view: String, spec: String): Role? = when (view) {
        "VivoSuperQSTileViewImpl" -> Role.BUTTON
        "VivoSuperQSConnectGroupTileViewImpl" -> Role.CONNECT
        "VivoSuperQSVolumeGroupTileViewImpl" -> Role.SOUND
        "VivoSuperQSFocusModeViewImpl", "VivoSuperQSPanelTileViewImpl" -> Role.PANEL
        "VivoSuperQSTileCustomViewImpl" -> when (spec) {
            "light_seek_bar" -> Role.BRIGHTNESS
            "volume_seek_bar" -> Role.VOLUME
            "music" -> Role.MEDIA
            else -> null
        }
        else -> null
    }

    /** 方形封面和外卡共用角心。按最近的两条边取留白，兼容镜像布局和像素取整。 */
    fun coverRadius(outer: Int, cardWidth: Int, left: Int, top: Int, width: Int, height: Int): Float? {
        // 非方形专辑图由播放器单独居中裁剪，不能把它的留白当作卡片内边距。
        if (width <= 0 || width != height) return null
        val gap = minOf(left, cardWidth - left - width, top)
        if (gap < 0) return null
        // 仅在内侧确实能放下同心圆弧时修正，避免小尺寸封面变成圆形。
        return (outer - gap).toFloat().takeIf { it > 0f && it < width / 2f }
    }

    // 图标留白由各个开关的资源决定。第三方磁贴、Wi-Fi 通话和策略禁用的图标保留原尺寸及颜色。
    fun symbolScale(spec: String, state: Int, restricted: Boolean): Float {
        if (restricted || state !in 1..2) return 1f
        return when (spec) {
            "portrait_mode", "bluetooth", "hotspot" -> 1.10f
            "flashlight", "calculator", "camera", "lower_power_mode", "night_mode", "location" -> 1.16f
            else -> 1f
        }
    }

    fun activeTint(spec: String, state: Int, restricted: Boolean): Int? {
        if (state != 2 || restricted) return null
        return when (spec) {
            "portrait_mode" -> RED
            "bluetooth", "hotspot" -> BLUE
            "flashlight" -> 0xFFFFAB0A.toInt()
            else -> null
        }
    }

    /** 仅替换静止的标准图标。录屏开始后要留出系统自己的倒计时、录制和停止标志。 */
    fun glyph(spec: String, state: Int, restricted: Boolean): Glyph? {
        if (restricted || state !in 1..2) return null
        return when (spec) {
            "flashlight" -> Glyph.FLASHLIGHT
            "calculator" -> if (state == 1) Glyph.CALCULATOR else null
            "screen_record" -> if (state == 1) Glyph.RECORD else null
            else -> null
        }
    }

    /** 系统用白色标识位于暗色轨道上的扬声器。静音和低液位保留这个对比度分支。 */
    fun speakerColor(original: Int): Int {
        val rgb = original and 0x00FFFFFF
        return if (rgb == 0x00FFFFFF) original else (original and -0x1000000) or (AUDIO and 0x00FFFFFF)
    }

    // 无名称时每侧从原生 10 dp 留白借 3 dp。列中心距和 66 dp 的单格最小高度保持不变。
    fun insetChange(side: Int, labels: Boolean, editing: Boolean, rounded: Boolean, portrait: Boolean): Int {
        if (labels || editing || !rounded || !portrait || side <= 0) return 0
        return (side * (3f / 56f)).roundToInt()
    }

    /** 只接受页面实际使用的规格。挂载时 0×0 只是占位，编辑后也可能换成同类的其他尺寸。 */
    data class Size(val width: Int, val height: Int) {
        fun matches(w: Int, h: Int, extra: Int = 0) = w == width + extra * 2 && h == height + extra * 2
    }

    fun nativeSize(role: Role, one: Int, two: Int): Size = when (role) {
        Role.BUTTON -> Size(one, one)
        Role.MEDIA, Role.CONNECT -> Size(two, two)
        Role.BRIGHTNESS, Role.VOLUME -> Size(one, two)
        Role.SOUND, Role.PANEL -> Size(two, one)
    }
}
