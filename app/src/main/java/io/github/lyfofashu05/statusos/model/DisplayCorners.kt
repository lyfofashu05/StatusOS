package io.github.lyfofashu05.statusos.model

import android.content.Context
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.RoundedCorner

object DisplayCorners {
    @Suppress("DEPRECATION")
    fun read(context: Context): ScreenCorners {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) error("Android 12 or higher is required to read screen corner radii")
        // 窗口内边距会随弹窗位置改变。桌面、设置和系统插件必须使用同一块内屏的数据。
        val display = checkNotNull(context.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY)) { "Built-in display not found" }
        val radii = listOf(
            RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
            RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT
        ).map { position ->
            checkNotNull(display.getRoundedCorner(position)) { "System did not report corner radius for position $position" }.radius
        }
        // getRealSize 返回当前分辨率下的显示坐标，屏幕模式的物理分辨率可能与它不同。
        val size = Point().also(display::getRealSize)
        return ScreenCorners.fromDisplay(radii, minOf(size.x, size.y), context.resources.displayMetrics.density)
    }
}
