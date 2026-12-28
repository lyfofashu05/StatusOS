package io.github.lyfofashu05.statusos.config

import io.github.lyfofashu05.statusos.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 公开版首次发行后，包名、框架入口和跨进程动作必须始终对应同一个安装包。 */
class PublicPackageTest {
    private val packageName = "io.github.lyfofashu05.statusos"

    @Test fun publicIdentityMatchesEntryAndShrinkRules() {
        assertEquals(packageName, BuildConfig.APPLICATION_ID)
        assertEquals(packageName, IosBarConfig.MODULE_PACKAGE)
        val entry = File("src/main/assets/xposed_init").readText().trim()
        assertEquals("$packageName.xposed.IosBarEntry", entry)
        assertTrue(File("proguard-rules.pro").readText().contains("-keep class $entry "))
        assertFalse(CornerScope.accepts(packageName, packageName, true, true))
    }

    @Test fun actionsHaveDistinctNamesWithinThePublicPackage() {
        val actions = setOf(
            IosBarConfig.ACTION_RELOAD_CONFIG, IosBarConfig.ACTION_PREVIEW_OVERRIDE,
            IosBarConfig.ACTION_WFC_FORCE_REQUEST, IosBarConfig.ACTION_WFC_STATUS_REQUEST,
            IosBarConfig.ACTION_WFC_STATUS_CHANGED, IosBarConfig.ACTION_WFC_AUTH_TOKEN
        )
        assertEquals(6, actions.size)
        assertTrue(actions.all { it.startsWith("$packageName.ACTION_") })
        val manifest = File("src/main/AndroidManifest.xml").readText()
            .replace("\${applicationId}", packageName)
        assertTrue(manifest.contains("android:name=\"${IosBarConfig.ACTION_WFC_STATUS_CHANGED}\""))
    }
}
