package io.github.lyfofashu05.statusos.xposed.surface

import android.graphics.ColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Animatable
import android.graphics.drawable.VectorDrawable
import android.widget.ImageView
import io.github.lyfofashu05.statusos.model.ControlCenterDesign

/** 仅调整图案。按钮的触摸框、标题、箭头以及宿主按压动画都在它的父层。 */
internal class ControlButton(private val image: ImageView, private val spec: String, private val side: Int) {
    private val x = image.scaleX
    private val y = image.scaleY
    private var scale = 1f
    private var tint: ColorFilter? = null
    private var color: Int? = null
    private var original: VectorDrawable? = null
    private var replacement: ControlGlyph? = null

    fun refresh(state: Int, restricted: Boolean) {
        val glyph = ControlCenterDesign.glyph(spec, state, restricted)
        val current = image.drawable
        if (glyph == null) {
            restoreGlyph()
        } else if (current is VectorDrawable) {
            // 系统可能在不换磁贴的情况下换图。始终还原最后一次收到的原图，绝不覆盖后来的动画。
            original = current
            if (replacement == null) replacement = ControlGlyph(glyph, side)
            image.setImageDrawable(replacement)
        }
        resize(ControlCenterDesign.symbolScale(spec, state, restricted))
        // 动画与策略滤镜由系统控制。仅对系统未另外着色的静态开关应用语义色。
        val desired = ControlCenterDesign.activeTint(spec, state, restricted)
        if (desired == null || image.drawable is Animatable) {
            clearTint()
            return
        }
        if (image.colorFilter != null && image.colorFilter !== tint) return
        if (desired != color) {
            tint = PorterDuffColorFilter(desired, PorterDuff.Mode.SRC_IN)
            color = desired
        }
        if (image.colorFilter !== tint) image.colorFilter = tint
    }

    private fun resize(next: Float) {
        if (scale == next) return
        image.scaleX = x * next
        image.scaleY = y * next
        scale = next
    }

    private fun clearTint() {
        if (tint != null && image.colorFilter === tint) image.clearColorFilter()
        tint = null
        color = null
    }

    private fun restoreGlyph() {
        if (replacement != null && image.drawable === replacement) image.setImageDrawable(original)
        original = null
    }

    fun restore() {
        resize(1f)
        clearTint()
        restoreGlyph()
    }
}
