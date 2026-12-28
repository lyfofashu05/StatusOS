package io.github.lyfofashu05.statusos.config

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CornerScopeTest {
    @Test fun onlyMainProcessesOfTargetedHostsEnterTheCardPath() {
        listOf(IosBarConfig.LAUNCHER_PACKAGE, IosBarConfig.SETTINGS_PACKAGE).forEach { host ->
            assertTrue(CornerScope.accepts(host, host, true, true))
            assertFalse(CornerScope.accepts(host, "$host:remote", true, true))
        }
        for (host in listOf("android", "com.vivo.systemuiplugin", IosBarConfig.MODULE_PACKAGE, IosBarConfig.SYSTEMUI_PACKAGE)) {
            assertFalse(CornerScope.accepts(host, host, true, true))
        }
    }

    @Test fun optionalHostRequiresItsOwnSystemAppProcess() {
        val pkg = "com.example.host"
        assertTrue(CornerScope.accepts(pkg, pkg, true, true))
        assertFalse(CornerScope.accepts(pkg, pkg, false, true))
        assertFalse(CornerScope.accepts(pkg, pkg, true, false))
        assertFalse(CornerScope.accepts(pkg, "$pkg:service", true, true))
    }
}
