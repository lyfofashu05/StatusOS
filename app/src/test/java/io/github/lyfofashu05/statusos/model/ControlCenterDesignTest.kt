package io.github.lyfofashu05.statusos.model

import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Role
import io.github.lyfofashu05.statusos.model.ControlCenterDesign.Glyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ControlCenterDesignTest {
    private val design = ControlCenterDesign

    @Test fun onlyKnownGridContainersAreStyled() {
        val grid = mapOf(
            "Tile" to Role.BUTTON, "ConnectGroupTile" to Role.CONNECT,
            "VolumeGroupTile" to Role.SOUND, "FocusMode" to Role.PANEL,
            "PanelTile" to Role.PANEL
        )
        for ((name, role) in grid) {
            assertEquals(role, design.role("VivoSuperQS${name}ViewImpl", "any"))
        }
        val custom = "VivoSuperQSTileCustomViewImpl"
        assertEquals(Role.BRIGHTNESS, design.role(custom, "light_seek_bar"))
        assertEquals(Role.VOLUME, design.role(custom, "volume_seek_bar"))
        assertEquals(Role.MEDIA, design.role(custom, "music"))
        assertNull(design.role(custom, "unrelated"))
        assertNull(design.role("VivoSuperQSGroupItemTileViewImpl", "music"))
        assertNull(design.role("VivoBaseQSTileViewImpl", "volume_seek_bar"))
    }

    @Test fun mediaCoverSharesTheCornerCenterInBothGridSizesAndDirections() {
        // X200 Ultra 的名称开关影响卡片边长，不改变封面与卡片边缘之间的 48 像素。
        for (card in listOf(528, 552)) {
            for (left in listOf(48, card - 48 - 176)) {
                assertEquals(64f, design.coverRadius(112, card, left, 48, 176, 176))
            }
        }
        for (density in 1..5) {
            val outer = 28 * density
            val gap = 12 * density
            val size = 44 * density
            assertEquals((outer - gap).toFloat(), design.coverRadius(outer, 132 * density, gap, gap, size, size))
        }
    }

    @Test fun mediaCoverUsesItsMeasuredInsetAndKeepsTheNativeArtworkBounds() {
        assertEquals(60f, design.coverRadius(112, 528, 52, 52, 176, 176))
        assertEquals(64f, design.coverRadius(112, 528, 48, 49, 176, 176))
        assertEquals(64f, design.coverRadius(112, 528, 49, 48, 176, 176))
        assertNull(design.coverRadius(112, 528, 48, 48, 176, 120))
        assertNull(design.coverRadius(112, 528, 48, 48, 120, 176))
        assertNull(design.coverRadius(112, 528, 0, 0, 0, 0))
        assertNull(design.coverRadius(112, 528, -1, 48, 176, 176))
        assertNull(design.coverRadius(112, 528, 353, 48, 176, 176))
        assertNull(design.coverRadius(112, 528, 120, 116, 176, 176))
        assertNull(design.coverRadius(112, 528, 48, 48, 128, 128))
    }

    @Test fun thirdPartyAndRestrictedSymbolsKeepTheirNativeState() {
        for (spec in listOf("custom(io.github.lyfofashu05.statusos/.WifiCallingTileService)", "", "other")) {
            assertEquals(1f, design.symbolScale(spec, 2, false))
            assertNull(design.activeTint(spec, 2, false))
        }
        for (spec in listOf("flashlight", "bluetooth", "portrait_mode", "hotspot")) {
            assertEquals(1f, design.symbolScale(spec, 2, true))
            assertNull(design.activeTint(spec, 2, true))
            for (value in listOf(-1, 0, 3)) {
                assertEquals(1f, design.symbolScale(spec, value, false))
                assertNull(design.activeTint(spec, value, false))
            }
            assertNull(design.activeTint(spec, 1, false))
        }
    }

    @Test fun activeColorsAndGlyphSizesFollowTheSpec() {
        for (name in listOf("portrait_mode", "bluetooth", "hotspot")) {
            assertEquals(1.1f, design.symbolScale(name, 1, false))
        }
        for (name in listOf("flashlight", "calculator", "camera", "lower_power_mode", "night_mode", "location")) {
            assertEquals(1.16f, design.symbolScale(name, 2, false))
        }
        assertEquals(0xFFFF5D63.toInt(), design.activeTint("portrait_mode", 2, false))
        assertEquals(0xFF168FFF.toInt(), design.activeTint("bluetooth", 2, false))
        assertEquals(design.activeTint("bluetooth", 2, false), design.activeTint("hotspot", 2, false))
        assertEquals(0xFFFFAB0A.toInt(), design.activeTint("flashlight", 2, false))
        assertNull(design.activeTint("camera", 2, false))
    }

    @Test fun customSymbolsAreLimitedToTheCorrectStates() {
        assertEquals(Glyph.CALCULATOR, design.glyph("calculator", 1, false))
        assertEquals(Glyph.RECORD, design.glyph("screen_record", 1, false))
        for (state in 1..2) assertEquals(Glyph.FLASHLIGHT, design.glyph("flashlight", state, false))
        for (spec in listOf("screen_record", "calculator")) assertNull(design.glyph(spec, 2, false))
        for (spec in listOf("calculator", "screen_record", "flashlight")) {
            for (state in listOf(0, 3)) assertNull(design.glyph(spec, state, false))
            assertNull(design.glyph(spec, 1, true))
        }
        for (spec in listOf("lower_power_mode", "hotspot", "custom(any)", "wifi", "")) {
            assertNull(design.glyph(spec, 1, false))
        }
    }

    @Test fun speakerRetainsTransparencyAndWhiteForLowLevels() {
        for (alpha in listOf(0, 72, 255)) {
            val white = (alpha shl 24) or 0xFFFFFF
            assertEquals(white, design.speakerColor(white))
            val color = design.speakerColor((alpha shl 24) or 0x222222)
            assertEquals(alpha, color ushr 24)
            assertEquals(0x00BDE5, color and 0xFFFFFF)
        }
        assertEquals(ControlCenterDesign.AUDIO, design.speakerColor(0xFF000000.toInt()))
    }

    @Test fun largerButtonsOnlyFitTheUnlabelledPortraitGrid() {
        for (bits in 0..15) {
            val offset = design.insetChange(224, bits and 1 != 0, bits and 2 != 0, bits and 4 != 0, bits and 8 != 0)
            assertEquals("网格状态 $bits", if (bits == 12) 12 else 0, offset)
        }
        for (density in 1..5) {
            val side = 56 * density
            val delta = design.insetChange(side, false, false, true, true)
            assertEquals(62 * density, side + 2 * delta)
            assertEquals(76 * density, side + 2 * delta + 2 * (10 * density - delta))
        }
        assertEquals(0, design.insetChange(0, false, false, true, true))
        assertEquals(0, design.insetChange(-1, false, false, true, true))
    }

    @Test fun onlyTheRecordedGridSizeAndOurOwnExpansionAreRecognized() {
        for (role in Role.entries) {
            val original = design.nativeSize(role, 224, 528)
            val w = if (role == Role.BRIGHTNESS || role == Role.VOLUME || role == Role.BUTTON) 224 else 528
            val h = if (role == Role.BUTTON || role == Role.PANEL || role == Role.SOUND) 224 else 528
            assertEquals(false, original.matches(0, 0))
            assertEquals(false, original.matches(-2, -2))
            assertEquals(true, original.matches(w, h))
            assertEquals(false, original.matches(w, h + 1))
            assertEquals(false, original.matches(w + 1, h))
            assertEquals(true, original.matches(w + 24, h + 24, 12))
            assertEquals(false, original.matches(w + 48, h + 48, 12))
        }
    }
}
