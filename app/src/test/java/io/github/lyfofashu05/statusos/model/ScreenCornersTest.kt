package io.github.lyfofashu05.statusos.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ScreenCornersTest {
    private val screen = ScreenCorners.fromDisplay(List(4) { 128 }, 1440, 4f)

    @Test fun x200UltraUsesPhysicalPixelsAndConcentricInsets() {
        assertEquals(128, screen.panel)
        assertEquals(32f, screen.panel / screen.density, 0f)
        assertEquals(96, screen.card)
        assertEquals(80, screen.control)
        assertEquals(98, screen.inset(30))
        assertEquals(0, screen.inset(150))
    }

    @Test fun densityOnlyScalesTheGap() {
        val zoom = ScreenCorners(128, 1440, 3.5f)
        assertEquals(128, zoom.panel)
        assertEquals(100, zoom.card)
        assertEquals(70f / 248f, zoom.iconRatio, 0f)
        val smaller = ScreenCorners(96, 1080, 3f)
        assertEquals(72, smaller.card)
        assertEquals(60, smaller.control)
        assertEquals(screen.iconRatio, smaller.iconRatio, 0f)
        assertEquals(63, ScreenCorners(84, 1080, 2.625f).card)
    }

    @Test fun onlySingleIconsScaleByTheirShortSide() {
        val ratio = requireNotNull(screen.singleIconRatio(1, 1, .25f))
        assertEquals(66f, ratio * 248, .0001f)
        assertEquals(33f, ratio * 124, .0001f)
        assertEquals(.5f / 1.4f, ScreenCorners(180, 1440, 4f).iconRatio, 0f)
        assertEquals(0f, ScreenCorners(24, 1440, 4f).iconRatio, 0f)
    }

    @Test fun multiCellMasksKeepTheirLayoutRadiusAndSingleCellThemesKeepTheirShape() {
        assertNull(screen.singleIconRatio(2, 1, .25f))
        assertNull(screen.singleIconRatio(1, 2, .25f))
        assertNull(screen.singleIconRatio(2, 2, .136f))
        assertNull(screen.singleIconRatio(4, 2, .136f))
        assertNull(screen.singleIconRatio(1, 1, 0f))
        assertNull(screen.singleIconRatio(1, 1, .5f))
    }

    @Test fun folderCornersAreConcentricWithVisibleIcons() {
        val outer = screen.folder(181, 151f / 181, 17, 16)
        val inner = 151 * screen.iconRatio
        assertEquals(71, outer)
        assertEquals(31f, outer - inner, .5f)
        assertEquals(outer, screen.folder(181, 151f / 181, 16, 17))
        assertEquals(screen.card, screen.folder(248, 1f, 30, 30))
        assertEquals(128, screen.folder(248, 1f, 70, 70))
    }

    @Test fun widgetsAndMultiCellIconsUseTheMatchingFolderGrid() {
        assertNull(ScreenCorners.folderShape(1, 1))
        assertNull(ScreenCorners.folderShape(0, 1))
        assertNull(ScreenCorners.folderShape(2, 0))
        assertEquals(4, ScreenCorners.folderShape(2, 1))
        assertEquals(4, ScreenCorners.folderShape(4, 1))
        assertEquals(5, ScreenCorners.folderShape(1, 2))
        assertEquals(5, ScreenCorners.folderShape(1, 3))
        assertEquals(6, ScreenCorners.folderShape(2, 2))
        assertEquals(6, ScreenCorners.folderShape(2, 3))
        assertEquals(6, ScreenCorners.folderShape(4, 2))
    }

    @Test fun controlCenterUsesTheBackgroundWidthWithoutTheLabel() {
        // 同一半径在 224 × 224 为圆形，在 528 × 224 为胶囊，在 528 × 528 仍有直边。
        assertEquals(112, ScreenCorners.tileRadius(224))
        assertEquals(84, ScreenCorners.tileRadius(168))
        assertEquals(83, ScreenCorners.tileRadius(167))
        assertEquals(96, screen.card)
        assertEquals(80, screen.control)
        assertEquals(128, screen.panel)
    }

    @Test fun actualFolderGridsUseTheirOwnInsets() {
        val visible = .8611111f
        assertEquals(70, screen.folder(181, visible, 17, 16))
        assertEquals(71, screen.folder(181, visible, 17, 33))
        assertEquals(76, screen.folder(201, visible, 23, 16))
        assertEquals(40, screen.folder(66, visible, 21, 20))
    }

    @Test fun continuousIconCurveLeavesTheCornerLabelVisible() {
        // 实测 154 像素图标在右下角的小字边界。按桌面三次超椭圆算最外侧像素是否在遮罩内。
        val side = 154f
        val extent = side * screen.iconRatio * 1.4f
        val start = side - extent
        val x = (132.5f - start) / extent
        val y = (148.5f - start) / extent
        org.junit.Assert.assertTrue(extent < side / 2f)
        org.junit.Assert.assertTrue(x * x * x + y * y * y < 1f)
        assertEquals(screen.card.toFloat(), 248 * screen.iconRatio + 30, .0001f)
    }

    @Test fun onlySystemControlledStylesAndTaskSurfacesAreAffected() {
        (100..102).forEach { assertEquals(96, screen.originStyle(it, true)) }
        (103..104).forEach { assertEquals(128, screen.originStyle(it, true)) }
        assertNull(screen.originStyle(100, false))
        assertNull(screen.originStyle(99, true))
        assertNull(screen.originStyle(105, true))
        assertEquals(128f, screen.taskStyle(0))
        assertEquals(128f, screen.taskStyle(1))
        assertNull(screen.taskStyle(2))
        assertEquals(96f, screen.taskStyle(3))
        assertNull(screen.taskStyle(4))
    }

    @Test fun invalidGeometryIsReportedBeforeHooksAreInstalled() {
        fun invalid(body: () -> Unit) = assertThrows(IllegalArgumentException::class.java) { body() }
        for (density in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            invalid { ScreenCorners(128, 1440, density) }
        }
        for (corners in listOf(emptyList(), listOf(128), listOf(128, 128, 127, 128), List(4) { 0 })) {
            invalid { ScreenCorners.fromDisplay(corners, 1440, 4f) }
        }
        invalid { ScreenCorners(128, 200, 4f) }
        invalid { screen.inset(-1) }
        invalid { ScreenCorners.tileRadius(0) }
        invalid { screen.folder(0, .8f, 16, 16) }
        invalid { screen.folder(181, 0f, 16, 16) }
        invalid { screen.folder(181, 1.1f, 16, 16) }
        invalid { screen.folder(181, 1f, -1, 16) }
        invalid { screen.folder(181, 1f, 16, -1) }
    }
}
