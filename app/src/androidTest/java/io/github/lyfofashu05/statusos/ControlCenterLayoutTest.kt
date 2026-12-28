package io.github.lyfofashu05.statusos

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RelativeLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.lyfofashu05.statusos.model.ControlCenterDesign
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Role
import io.github.lyfofashu05.statusos.xposed.surface.ControlCenterLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ControlCenterLayoutTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** 按实机顺序先挂载占位视图，再由状态回调写入尺寸。检查反复写回、编辑、回收时是否累积偏移。 */
    @Test fun sizeChangesDoNotAccumulateOrMoveTheGrid() = instrumentation.runOnMainSync {
        val context = instrumentation.targetContext
        for (role in Role.entries) {
            val grid = RelativeLayout(context)
            if (role == Role.BUTTON) grid.setPadding(0, 24, 0, 0) else grid.setPadding(40, 40, 40, 40)
            val tile = FrameLayout(context)
            val body = View(context)
            grid.addView(tile, RelativeLayout.LayoutParams(-2, -2))
            tile.addView(body, FrameLayout.LayoutParams(0, 0))
            val layout = ControlCenterLayout(tile, grid, body, role, 224, 528)
            assertNull(layout.apply(12))
            val size = ControlCenterDesign.nativeSize(role, 224, 528)
            val custom = role in listOf(Role.MEDIA, Role.BRIGHTNESS, Role.VOLUME)
            fun hostUpdate() {
                body.layoutParams = FrameLayout.LayoutParams(size.width, size.height)
                if (custom) {
                    tile.layoutParams.width = size.width
                    tile.layoutParams.height = size.height
                }
            }
            fun verify(offset: Int) {
                assertEquals(size.width + offset * 2, body.layoutParams.width)
                assertEquals(size.height + offset * 2, body.layoutParams.height)
                val params = tile.layoutParams as ViewGroup.MarginLayoutParams
                if (custom) {
                    assertEquals(body.layoutParams.width, params.width)
                    assertEquals(body.layoutParams.height, params.height)
                } else {
                    assertEquals(-2, params.width)
                    assertEquals(-2, params.height)
                }
                if (role == Role.BUTTON) {
                    assertEquals(-offset, params.topMargin)
                    assertEquals(offset, params.bottomMargin)
                    assertEquals(24, grid.paddingTop)
                } else {
                    assertEquals(40 - offset, grid.paddingLeft)
                    assertEquals(40 - offset, grid.paddingRight)
                    assertEquals(size.width + 80, grid.paddingLeft + grid.paddingRight + body.layoutParams.width)
                }
            }
            repeat(3) {
                hostUpdate()
                assertEquals(124, layout.apply(12))
                assertNull(layout.apply(12))
                verify(12)
                hostUpdate()
                assertEquals(124, layout.apply(12))
                verify(12)
                assertEquals(112, layout.apply(0))
                assertNull(layout.apply(0))
                verify(0)
            }
        }
    }

    @Test fun otherWidgetSizesAndSmallGapsStayUnderSystemControl() = instrumentation.runOnMainSync {
        val context = instrumentation.targetContext
        val grid = RelativeLayout(context)
        val tile = FrameLayout(context)
        val body = View(context)
        grid.addView(tile)
        tile.addView(body, FrameLayout.LayoutParams(528, 528))
        val layout = ControlCenterLayout(tile, grid, body, Role.CONNECT, 224, 528)
        assertNull(layout.apply(12))
        assertEquals(528, body.layoutParams.width)
        grid.setPadding(40, 40, 40, 40)
        assertEquals(124, layout.apply(12))
        body.layoutParams = FrameLayout.LayoutParams(1136, 528)
        assertEquals(112, layout.apply(12))
        assertEquals(1136, body.layoutParams.width)
        assertEquals(528, body.layoutParams.height)
        assertEquals(40, grid.paddingLeft)
        assertNull(layout.apply(12))
    }
}
