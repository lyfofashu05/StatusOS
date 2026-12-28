package io.github.lyfofashu05.statusos.brightness

import io.github.lyfofashu05.statusos.xposed.brightness.BrightnessHandoff
import io.github.lyfofashu05.statusos.xposed.brightness.DragTime
import io.github.lyfofashu05.statusos.xposed.brightness.LightBand
import io.github.lyfofashu05.statusos.xposed.brightness.VideoPlayback
import org.junit.Assert.*
import org.junit.Test

class BrightnessHandoffTest {
    private val state = BrightnessHandoff()
    private val room = LightBand(118f, 70, 180)

    private fun frame(raw: Float, gesture: Long? = 10L, value: Float = raw,
                      name: String = "player", playing: Boolean = true, auto: Boolean = true) {
        state.sample(name, playing, auto, raw, value, gesture, .35f)
    }

    private fun adjust(to: Float = .72f, auto: Boolean = true) {
        frame(.38f, auto = auto)
        frame(to, auto = auto)
    }

    @Test fun brighterAndDarkerBothSurviveRepeatedUpdatesAndExit() {
        for (target in listOf(.17f, .72f, 1f)) {
            adjust(target)
            frame(target, null, playing = false)
            assertTrue(state.tracking)
            assertEquals(target, state.release(true, room))
            assertFalse(state.tracking)
            repeat(30) { assertEquals(target, state.target(true, .36f, room)) }
            assertNull(state.release(true, room))
            assertTrue(state.holding)
        }
    }

    @Test fun effectiveValueWinsEvenWhenRawIsZero() {
        frame(.1f)
        frame(0f, value = .00007f)
        assertEquals(.00007f, state.release(true, room))
        assertEquals(.00007f, state.target(true, .42f, room))
    }

    @Test fun noPlaybackAndOneFrameOrTapNeverStartAHold() {
        frame(.2f, playing = false)
        frame(.7f, playing = false)
        assertFalse(state.tracking)
        assertNull(state.release(true, room))
        frame(.5f)
        frame(.5f)
        assertNull(state.release(true, room))
        frame(.45f, 20L)
        frame(.48f, 21L)
        assertNull(state.release(true, room))
        repeat(8) { frame(.2f + .04f * it, null) }
        assertNull(state.release(true, room))
    }

    @Test fun explicitRestoreBeforeReleasingDoesNotFlashOrReplaceChoice() {
        frame(.54f, null)
        adjust()
        assertEquals(.72f, state.request("player", .54f, null))
        // 兼容按整型滑杆取整的旧播放器。
        frame(state.request("player", .541f, null), null)
        assertEquals(.72f, state.release(true, room))
        assertEquals(.54f, state.request("player", .54f, null))
        adjust()
        assertEquals(.72f, state.request("player", .35f, null))
        assertEquals(.35f, state.request("other", .35f, null))
        assertEquals(.35f, state.request("player", .35f, 22L))
        assertEquals(.93f, state.request("player", .93f, null))
    }

    @Test fun laterGestureAndExternalWindowAreIndependent() {
        adjust()
        frame(.52f, 13L)
        frame(.19f, 13L)
        assertEquals(.19f, state.release(true, room))
        frame(.8f, null, name = "scanner", playing = false)
        assertFalse(state.holding)
        adjust()
        frame(.62f, name = "other")
        assertNull(state.release(true, room))
        adjust()
        frame(.88f, null)
        assertNull(state.release(true, room))
    }

    @Test fun playerPresetAndPreviousSystemBrightnessAreSeparateRestoreValues() {
        for (reset in listOf(.35f, .53f)) {
            state.clear()
            frame(.53f, null)
            adjust(.68f)
            assertEquals(.68f, state.request("player", reset, null))
            frame(state.request("player", reset, null), null)
            assertEquals(.68f, state.release(true, room))
        }
    }

    @Test fun playerCanRestoreThePreviousVideosEffectiveBrightness() {
        adjust(.71f)
        state.release(true, room)
        frame(.53f, null)
        adjust(.24f)
        assertEquals(.24f, state.request("player", .71f, null))
        assertEquals(.24f, state.request("player", .35f, null))
        assertEquals(.24f, state.request("player", .53f, null))
        assertEquals(.51f, state.request("player", .51f, null))
    }

    @Test fun systemSliderLockAndModeChangeReleaseImmediately() {
        adjust()
        state.clear()
        assertNull(state.release(true, room))
        adjust()
        state.release(true, room)
        state.clear()
        assertNull(state.target(true, .55f, room))
        adjust()
        assertNull(state.release(false, null))
        adjust()
        state.release(true, room)
        assertNull(state.target(false, .55f, null))
        assertFalse(state.holding)
    }

    @Test fun manualBrightnessIgnoresAmbientChangesUntilReset() {
        adjust(.25f, auto = false)
        assertEquals(.25f, state.release(false, null))
        assertEquals(.25f, state.target(false, .3f, LightBand(600f, 400, 900)))
        assertNull(state.target(true, .3f, room))
    }

    @Test fun useManufacturerLightBandInsteadOfIndependentLuxThreshold() {
        for (next in listOf(LightBand(180f, 105, 225), LightBand(65f, 32, 91))) {
            adjust()
            state.release(true, room)
            assertEquals(.72f, state.target(true, .37f, LightBand(137f, 113, 173)))
            assertNull(state.target(true, .41f, next))
            assertFalse(state.holding)
        }
    }

    @Test fun temporarilyUnknownLuxWaitsForFirstValidReading() {
        val unknown = LightBand(-1f, -1, 0)
        assertFalse(unknown.valid)
        assertFalse(LightBand(Float.NaN, -1, 4).valid)
        assertFalse(LightBand(32f, 50, 80).valid)
        assertTrue(LightBand(0f, -1, 2).valid)
        assertFalse(room.crossedBy(unknown))
        assertFalse(unknown.crossedBy(room))
        adjust()
        state.release(true, unknown)
        assertEquals(.72f, state.target(true, .4f, unknown))
        assertEquals(.72f, state.target(true, .4f, room))
        assertNull(state.target(true, .4f, LightBand(400f, 380, 540)))
    }

    @Test fun invalidWindowNeverForcesDisplayAndExceptionalTargetsPassThrough() {
        for (value in listOf(Float.NaN, -.1f, 1.3f, Float.POSITIVE_INFINITY)) {
            adjust()
            assertEquals(value, state.request("player", value, null))
            frame(value)
            assertFalse(state.tracking)
            adjust()
            frame(.41f, value = value)
            assertFalse(state.tracking)
            adjust()
            state.release(true, room)
            assertNull(state.target(true, value, room))
        }
        frame(.5f, name = "")
        assertFalse(state.tracking)
        frame(.6f)
        frame(.3f, auto = false)
        assertNull(state.release(false, null))
    }

    @Test fun moveEvidenceExpiresAndDoesNotCrossNewGesture() {
        val drag = DragTime()
        assertNull(drag.current(7))
        drag.moved(500, 700)
        assertNull(drag.current(699))
        assertEquals(500L, drag.current(700))
        assertEquals(500L, drag.current(880))
        assertNull(drag.current(881))
        drag.moved(945, 1000)
        assertEquals(945L, drag.current(1005))
        drag.clear()
        assertNull(drag.current(1010))
    }

    @Test fun videoOwnerIsScopedToLiveDecoders() {
        val playback = VideoPlayback()
        playback.start(1) { setOf("first", "alsoFirst") }
        playback.start(1) { error("多解码器无需重复查询") }
        playback.start(2) { setOf("second") }
        playback.start(3) { emptySet() }
        playback.stop(3)
        playback.stop(1)
        assertTrue(playback.contains("alsoFirst"))
        playback.stop(1)
        assertFalse(playback.contains("first"))
        assertTrue(playback.contains("second"))
        assertTrue(playback.active)
        playback.reset()
        assertFalse(playback.active)
        assertFalse(playback.contains("second"))
    }
}
