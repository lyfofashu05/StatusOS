package io.github.lyfofashu05.statusos.xposed.surface

import de.robv.android.xposed.XposedBridge
import io.github.lyfofashu05.statusos.model.ScreenCorners
import java.util.concurrent.ConcurrentHashMap

/** 让同级的小组件、多格应用图标和文件夹共享桌面的实际网格，动画继续由桌面插值。 */
internal object FolderCornerHook {
    fun install(loader: ClassLoader, corners: ScreenCorners) {
        val int = Integer.TYPE
        val bool = java.lang.Boolean.TYPE
        val layout = loader.loadClass("y3.b")
        val cell = layout.getDeclaredMethod("T", int, int, int, int, int, int, bool)
        // 与 ContainerForIconInFolder.updateParams 使用同一份布局缓存。按参数查询，避免取到并行预览的尺寸。
        val grid = layout.getDeclaredMethod("f0", int, int, bool, int, int)
        val type = grid.returnType
        val size = type.getDeclaredField("t")
        val fraction = type.getDeclaredField("E")
        val left = type.getDeclaredField("l")
        val top = type.getDeclaredField("m")
        val reported = ConcurrentHashMap.newKeySet<Int>()

        cell.radius("Launcher card") { call ->
            val args = call.args
            val x = args[0] as Int
            val y = args[1] as Int
            val shape = ScreenCorners.folderShape(x, y) ?: return@radius null
            if ((call.result as Int) <= 0) return@radius null
            // 原方法顺序为跨度、布局、主题、图标样式、图标尺寸、显示标题。
            val params = grid.invoke(call.thisObject, args[2], args[5], args[6], shape, args[4])
                ?: return@radius null
            val cellPx = size.getInt(params)
            val visible = fraction.getFloat(params)
            val gapX = left.getInt(params)
            val gapY = top.getInt(params)
            val target = corners.folder(cellPx, visible, gapX, gapY)
            if (reported.add(target)) {
                XposedBridge.log("StatusOS: launcher grid ${x}×$y, cell=$cellPx visible=$visible " +
                    "gap=$gapX,$gapY radius=$target px")
            }
            target
        }
    }
}
