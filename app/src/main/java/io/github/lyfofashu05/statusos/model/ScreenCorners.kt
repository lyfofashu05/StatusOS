package io.github.lyfofashu05.statusos.model

import kotlin.math.roundToInt

/** 使用显示器和宿主同一坐标系的像素值，防止显示缩放后把屏幕半径再乘一次密度。 */
class ScreenCorners(val panel: Int, val shortSide: Int, val density: Float) {
    init {
        require(panel > 0 && panel <= shortSide / 2) { "Invalid screen corner radius or short side" }
        require(density.isFinite() && density > 0f) { "Invalid display density" }
    }

    // 通知、底栏和设置分组采用 8 dp 层间距。展开音量面板中的控件再向内收 4 dp。
    val card = inset((8 * density).roundToInt())
    val control = inset((12 * density).roundToInt())

    // 底栏属于内层卡片。桌面的连续曲线延伸至名义半径的 1.4 倍，越过短边中点后会更接近圆形，
    // 把整屏半径直接套在底栏会切掉图标右下角的文字。按实测留白从卡片向内收，保持不同尺寸同形。
    // X200U 底栏高 308 px，图标 248 px。桌面并行测量多种预览，不能依赖最后一次尺寸回调。
    val iconRatio = ((card * REFERENCE_WIDTH / shortSide - REFERENCE_GAP) / REFERENCE_ICON)
        .coerceIn(0f, 0.5f / ICON_CURVE_EXTENT)

    fun inset(gapPx: Int): Int {
        require(gapPx >= 0)
        return (panel - gapPx).coerceAtLeast(0)
    }

    /** 布局阶段仍然保有实际跨度。多格外框由文件夹网格计算，单格直角和正圆主题沿用原样。 */
    fun singleIconRatio(spanX: Int, spanY: Int, original: Float): Float? =
        if (spanX == 1 && spanY == 1 && original > 0f && original < 0.5f) iconRatio else null

    /**
     * 大文件夹允许直接点击里面的图标。先扣除图标透明边，再从图标的弧线向外推算外框。
     * 网格在两个方向上可能有不足一像素的取整差，取较窄的留白，避免切到贴边图标。
     */
    fun folder(cell: Int, visibleFraction: Float, left: Int, top: Int): Int {
        require(cell > 0 && visibleFraction > 0f && visibleFraction <= 1f && left >= 0 && top >= 0)
        val side = cell * visibleFraction
        val gap = minOf(left, top) + (cell - side) / 2f
        return minOf(panel, (side * iconRatio + gap).roundToInt())
    }

    /** OriginUI 100 至 102 用于分组、菜单和卡片，103 和 104 用于外层面板和屏幕轮廓。 */
    fun originStyle(style: Int, followsSystem: Boolean): Int? = when {
        !followsSystem -> null
        style in 100..102 -> card
        style == 103 || style == 104 -> panel
        else -> null
    }

    /** 最近任务保留底部操作条和分屏自身的形状。 */
    fun taskStyle(role: Int): Float? = when (role) {
        0, 1 -> panel.toFloat()
        3 -> card.toFloat()
        else -> null
    }

    companion object {
        private const val REFERENCE_WIDTH = 1440f
        private const val REFERENCE_ICON = 248f
        private const val REFERENCE_GAP = (308f - REFERENCE_ICON) / 2f
        private const val ICON_CURVE_EXTENT = 1.4f

        /**
         * 桌面 17.0.0.404 的 g4.z 把横向、纵向、双向多格分别编码为 4、5、6。
         * 宽组件复用普通组件的角，不能随列数不断放大。单格图标不需要文件夹网格。
         */
        fun folderShape(spanX: Int, spanY: Int): Int? = when {
            spanX <= 0 || spanY <= 0 -> null
            spanX > 1 && spanY > 1 -> 6
            spanX > 1 -> 4
            spanY > 1 -> 5
            else -> null
        }

        /** 控制中心共用一个半径。单格取半宽，长条自然成为胶囊，组合卡片保留圆角矩形。 */
        fun tileRadius(singleTileWidth: Int): Int {
            require(singleTileWidth > 0) { "Invalid Control Center single tile width" }
            return singleTileWidth / 2
        }

        fun fromDisplay(radii: List<Int>, shortSide: Int, density: Float): ScreenCorners {
            require(radii.size == 4 && radii.all { it == radii.first() }) { "Incomplete or mismatched screen corner radii: $radii" }
            return ScreenCorners(radii.first(), shortSide, density)
        }
    }
}
