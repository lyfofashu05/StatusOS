package io.github.lyfofashu05.statusos.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SurfaceOptionsTest {
    @Test fun pluginIsLoadedForEachIndependentFeature() {
        for (flags in 0..7) {
            val options = SurfaceOptions(flags and 1 != 0, flags and 2 != 0, flags and 4 != 0)
            assertEquals("开关组合 $flags", flags != 0, options.needsPlugin)
        }
    }

    @Test fun upgradeDoesNotChangeTheControlCenterWithoutConsent() {
        assertFalse(IosBarConfig.DEFAULT_IOS_CONTROL_CENTER)
        assertFalse(IosBarConfig.DEFAULT_VIDEO_BRIGHTNESS)
        assertEquals(5, setOf(
            IosBarConfig.KEY_VIDEO_BRIGHTNESS,
            IosBarConfig.KEY_ENABLED, IosBarConfig.KEY_IOS_CONTROL_CENTER,
            IosBarConfig.KEY_IOS_VOLUME, IosBarConfig.KEY_UNIFIED_CORNERS
        ).size)
    }
}
