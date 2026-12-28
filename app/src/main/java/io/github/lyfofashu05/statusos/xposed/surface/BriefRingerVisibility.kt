package io.github.lyfofashu05.statusos.xposed.surface

import android.view.View
import android.view.ViewTreeObserver

/**
 * 简洁弹窗在每次关闭时重置铃声按钮，底部弹窗还会在显示回调里再次打开它。
 * 只跟随这两枚按钮的挂载周期，保留布局尺寸和独立的来电提示文字。
 */
internal class BriefRingerVisibility(private val button: View) :
    View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {

    init {
        hideWhenVisible()
        button.addOnAttachStateChangeListener(this)
        if (button.isAttachedToWindow) onViewAttachedToWindow(button)
    }

    override fun onViewAttachedToWindow(view: View) {
        hideWhenVisible()
        view.viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onViewDetachedFromWindow(view: View) {
        view.viewTreeObserver.removeOnPreDrawListener(this)
    }

    override fun onPreDraw(): Boolean {
        hideWhenVisible()
        return true
    }

    private fun hideWhenVisible() {
        if (button.visibility == View.VISIBLE) button.visibility = View.INVISIBLE
    }
}
