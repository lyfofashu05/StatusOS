package io.github.lyfofashu05.statusos.xposed.surface

import android.view.View
import android.view.ViewGroup
import io.github.lyfofashu05.statusos.model.ControlCenterDesign
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Role

/** 只缓存方法，不缓存尺寸。系统切换密度时会重新选择对应显示器的资源。 */
internal class ControlCenterMetric(loader: ClassLoader) {
    private val sizes = loader.loadClass("com.vivo.systemuiplugin.systemui.vivoqscenter.mvvm.model.TileSizeEnum")
    private val single = sizes.getDeclaredField("SIZE_1x1")
    // 旧版统一圆角只使用单格宽度，控制中心开关关闭时无需查询组合卡。
    private val double by lazy { sizes.getDeclaredField("SIZE_2x2") }
    private val width = sizes.getDeclaredMethod("getBgWidthPx")

    fun side(): Int = (width.invoke(single.get(null)) as Int).also { check(it > 0) }
    fun wide(): Int = (width.invoke(double.get(null)) as Int).also { check(it > 0) }
}

/** 使用原生网格每格已分配的空隙。编辑、回收和重新显示名称时，撤销本次持有的尺寸差。 */
internal class ControlCenterLayout(
    private val tile: View,
    private val grid: ViewGroup,
    private val body: View,
    private val role: Role,
    val side: Int,
    wide: Int
) {
    private val native = ControlCenterDesign.nativeSize(role, side, wide)
    private var expansion = 0
    private var padding = 0
    private val isSlider = role == Role.BRIGHTNESS || role == Role.VOLUME

    /** 只有实际改动了尺寸才返回短边半径，供宿主同步轮廓。 */
    fun apply(change: Int): Int? {
        if (change == 0 && expansion == 0) return null
        // 插件首次处理状态才把 0×0 写成真正的布局尺寸，主题刷新也会重写。每次都以原生规格为基准。
        val size = body.layoutParams
        val ours = expansion != 0 && native.matches(size.width, size.height, expansion)
        if (ours && expansion == change) return null
        val supported = ours || native.matches(size.width, size.height)
        if (!supported && expansion == 0) return null
        val next = if (supported) change else 0
        val delta = next - expansion
        val width = native.width + next * 2
        val height = native.height + next * 2
        if (role == Role.BUTTON) {
            // 单格居中靠上。上下边距一增一减，以免挤掉下一行或改变原本的滚动距离。
            if (delta != 0) {
                val params = tile.layoutParams as ViewGroup.MarginLayoutParams
                params.topMargin -= delta
                params.bottomMargin += delta
                tile.layoutParams = params
            }
        } else {
            if (expansion == 0) padding = grid.paddingLeft
            if (padding < next) return null
            val inset = padding - next
            grid.setPadding(inset, inset, inset, inset)
            if (supported && (isSlider || role == Role.MEDIA)) tile.resize(width, height)
        }
        if (supported) body.resize(width, height)
        expansion = next
        return side / 2 + next
    }

    private fun View.resize(width: Int, height: Int) {
        val params = layoutParams
        if (params.width == width && params.height == height) return
        params.width = width
        params.height = height
        layoutParams = params
    }
}
