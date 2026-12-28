package io.github.lyfofashu05.statusos.model

import io.github.lyfofashu05.statusos.model.IosStatusRules as Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 只用纯数据校验迁移边界，无需操作设备的真实网络、通话和飞行模式。 */
class StatusMigrationTest {
    private val primary = SimSignalState(
        subId = 1, slotIndex = 0, level = 0, inService = false, isDataSim = true,
        ratLabel = "5G", carrierName = "无服务"
    )
    private val secondary = SimSignalState(
        subId = 2, slotIndex = 1, level = 3, inService = true, isDataSim = false,
        ratLabel = "4G", carrierName = "运营商乙"
    )

    @Test fun emptyAndSingleSimHeadersUseNoDualSimBadge() {
        val empty = NetworkDisplayState()
        assertNull(Rules.resolveVisibleRatLabel(empty))
        assertEquals(ControlCenterRow(ControlCenterLeadingIcon.NONE, null, null, "No SIM"),
            Rules.resolveControlCenterRows(empty).single())
        val row = Rules.resolveControlCenterRows(empty.copy(sims = listOf(secondary))).single()
        assertNull(row.badge)
        assertEquals("运营商乙", row.text)
    }

    @Test fun inactiveDataSimNeverContributesItsOldNetworkType() {
        val state = NetworkDisplayState(sims = listOf(secondary, primary))
        assertEquals("4G", Rules.resolveVisibleRatLabel(state))
        assertNull(Rules.resolveVisibleRatLabel(state.copy(sims = listOf(primary))))
        assertNull(Rules.resolveVisibleRatLabel(state.copy(sims = listOf(secondary.copy(ratLabel = "")))))
        assertEquals("4G++", Rules.formatTelephonyRat(13, 2))
        assertFalse(Rules.isEligibleWifiNetwork(false, false, true, true, true, true))
    }

    @Test fun wifiCallingRowsKeepLineIdentityAndOneLeadingAirplaneGlyph() {
        val first = primary.copy(wifiCallingMode = WifiCallingMode.WIFI, homeCarrierName = "运营商甲")
        val second = secondary.copy(wifiCallingMode = WifiCallingMode.WIFI)
        val state = NetworkDisplayState(airplaneMode = true, sims = listOf(second, first))
        val rows = Rules.resolveControlCenterRows(state)
        assertEquals(listOf("P", "S"), rows.map { it.badge })
        assertEquals(listOf(ControlCenterLeadingIcon.AIRPLANE, ControlCenterLeadingIcon.NONE),
            rows.map { it.leadingIcon })
        assertEquals(listOf("运营商甲 Wi-Fi", "运营商乙 Wi-Fi"), rows.map { it.text })
        assertNull(Rules.resolveControlCenterRows(state.copy(sims = listOf(first))).single().badge)
    }

    @Test fun unknownCarrierDoesNotLeakPlaceholdersIntoWifiCallingLabels() {
        assertTrue(Rules.isGenericSimPlaceholder(null))
        assertTrue(Rules.isGenericSimPlaceholder("  "))
        assertTrue(Rules.isEmergencyOrNoServiceLabel(null))
        assertEquals("", Rules.resolveHomeCarrierName("卡 1", "无信号", null, "SIM 1"))
        assertEquals("", Rules.resolveCarrierName(null, "No service", null, null, "无信号"))
        assertEquals("SIM 2", Rules.resolveCarrierName(null, null, null, null, "SIM 2"))
        assertNull(Rules.resolveKeyguardWifiCallingText(null))
        val unknown = primary.copy(wifiCallingMode = WifiCallingMode.WIFI, homeCarrierName = "卡 1")
        assertEquals("Wi-Fi", Rules.resolveKeyguardWifiCallingText(unknown))
        assertEquals("using Cellular Data", Rules.resolveKeyguardWifiCallingText(
            unknown.copy(wifiCallingMode = WifiCallingMode.CELLULAR_DATA)))
    }

    @Test fun networkRegistrationOverridesStaleVendorFlag() {
        assertEquals(WifiCallingMode.WIFI, Rules.resolveWifiCallingMode(Rules.IMS_TRANSPORT_WLAN, 0, null, false))
        assertEquals(WifiCallingMode.NONE, Rules.resolveWifiCallingMode(null, 0, Rules.IMS_REG_TECH_NR, true))
        assertEquals(WifiCallingMode.NONE, Rules.resolveWifiCallingMode(Rules.IMS_TRANSPORT_WWAN, 0, null, true))
        assertEquals(WifiCallingMode.WIFI, Rules.resolveWifiCallingMode(null, 0, Rules.IMS_REG_TECH_NONE, true))
    }

    @Test fun wifiCallingTileShowsConnectionStateWithoutCarrierName() {
        val pending = WifiCallingTileState(targetSubId = 2, carrierLabel = "无服务", synced = true)
        assertEquals("Waiting for Wi-Fi", Rules.resolveWifiCallingTileUi(pending).subtitle)
        assertEquals("Tap to enable", Rules.resolveWifiCallingTileUi(pending.copy(wifiConnected = true)).subtitle)
        assertEquals("Connected", Rules.resolveWifiCallingTileUi(pending.copy(active = true, carrierLabel = "")).subtitle)
        assertEquals("Error", Rules.resolveWifiCallingTileUi(pending.copy(lastResult = "注册异常")).label)
        assertEquals("Error", Rules.resolveWifiCallingTileUi(pending.copy(lastResult = "Failed to enable")).label)
        val registered = secondary.copy(wifiCallingMode = WifiCallingMode.WIFI)
        assertEquals(registered, Rules.selectWifiCallingTargetSim(listOf(primary, registered), setOf(2)))
    }

    @Test fun narrowEarKeepsOnlyTheIconThatFits() {
        fun fit(signal: Int, wifi: Int, space: Int) =
            Rules.resolveClusterLayout(signal.toFloat(), wifi.toFloat(), true, 6f, 2f, space)
        val none = ClusterSlotVisibility(false, false, 0f)
        val signalOnly = ClusterSlotVisibility(true, false, 0f)
        val wifiOnly = ClusterSlotVisibility(false, true, 0f)
        assertEquals(none, fit(18, 20, 0))
        assertEquals(none, fit(18, 20, 10))
        assertEquals(signalOnly, fit(18, 20, 18))
        assertEquals(wifiOnly, fit(0, 20, 20))
        assertEquals(none, fit(0, 20, 10))
        assertEquals(signalOnly, fit(18, 0, 18))
        assertEquals(none, fit(18, 0, 10))
        assertEquals(none, fit(0, 0, 20))
        assertEquals(TrailingGroupPlacement(0, 0f),
            Rules.resolveTrailingGroupPlacement(90f, 120f, 111f, 20f, 10f))
    }

    @Test fun clockOnlyStripsTheZeroFromARecognizedTime() {
        for (value in listOf("", "09", "09时30分", "0a:30", "00:04")) {
            assertEquals(value, Rules.formatIosClockText(value))
        }
    }
}
