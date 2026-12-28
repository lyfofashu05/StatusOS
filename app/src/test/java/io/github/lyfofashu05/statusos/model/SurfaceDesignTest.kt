package io.github.lyfofashu05.statusos.model

import io.github.lyfofashu05.statusos.model.SurfaceDesign.Glyph
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SurfaceDesignTest {
    @Test fun progressUsesEachStreamsRangeAndClampsSpringOvershoot() {
        assertEquals(0f, SurfaceDesign.fillFraction(-1, 15000), 0f)
        assertEquals(1f, SurfaceDesign.fillFraction(15015, 15000), 0f)
        assertEquals(.5f, SurfaceDesign.fillFraction(7500, 15000), 0f)
        assertEquals(44f / 150, SurfaceDesign.fillFraction(44, 150), 0f)
        assertEquals(.2f, SurfaceDesign.fillFraction(1, 5), 0f)
        assertThrows(IllegalArgumentException::class.java) { SurfaceDesign.fillFraction(1, 0) }
    }

    @Test fun muteTakesPriorityOverOutputAndStream() {
        assertEquals(Glyph.MUTED, SurfaceDesign.glyph(3, true, true, .8f))
        assertEquals(Glyph.MUTED, SurfaceDesign.glyph(4, false, false, 0f))
        assertEquals(Glyph.HEADSET, SurfaceDesign.glyph(3, false, true, .2f))
        for (stream in listOf(0, 6)) assertEquals(Glyph.CALL, SurfaceDesign.glyph(stream, false, false, .1f))
        for (stream in listOf(2, 5)) assertEquals(Glyph.RINGER, SurfaceDesign.glyph(stream, false, false, .3f))
        assertEquals(Glyph.ALARM, SurfaceDesign.glyph(4, false, false, .6f))
        assertEquals(Glyph.SPEAKER, SurfaceDesign.glyph(3, false, false, .2f))
    }

    @Test fun speakerWavesAndShrinkAnimationFollowTheirBoundaries() {
        assertEquals(listOf(0, 1, 2, 3, 3), listOf(0f, .1f, 1f / 3f, 2f / 3f, 1f).map(SurfaceDesign::waves))
        assertEquals(listOf(0f, 0f, .5f, 1f, 1f), listOf(6f, 14f, 21f, 28f, 40f).map(SurfaceDesign::symbolAlpha))
    }
}
