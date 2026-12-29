package io.github.lyfofashu05.statusos.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IosStatusModelsTest {

    @Test
    fun orderSimsForIos_putsDataSimFirstRegardlessOfSlotIndex() {
        val sim0 = SimSignalState(subId = 1, slotIndex = 0, level = 2, inService = true, isDataSim = false, ratLabel = "4G")
        val sim1 = SimSignalState(subId = 14, slotIndex = 1, level = 4, inService = true, isDataSim = true, ratLabel = "5G")

        val ordered = IosStatusRules.orderSimsForIos(listOf(sim0, sim1))
        assertEquals(listOf(sim1, sim0), ordered)
    }

    @Test
    fun mapWifiRssiToIosBars_mapsThresholdAccurately() {
        assertEquals(3, IosStatusRules.mapWifiRssiToIosBars(-50))
        assertEquals(3, IosStatusRules.mapWifiRssiToIosBars(-70))
        assertEquals(2, IosStatusRules.mapWifiRssiToIosBars(-71))
        assertEquals(2, IosStatusRules.mapWifiRssiToIosBars(-82))
        assertEquals(1, IosStatusRules.mapWifiRssiToIosBars(-83))
        assertEquals(1, IosStatusRules.mapWifiRssiToIosBars(-95))
    }

    @Test
    fun isValidWifiRssi_rejectsInvalidSentinelAndPositiveValues() {
        assertTrue(IosStatusRules.isValidWifiRssi(-19))
        assertTrue(IosStatusRules.isValidWifiRssi(-126))
        assertTrue(IosStatusRules.isValidWifiRssi(0))
        assertFalse(IosStatusRules.isValidWifiRssi(IosStatusRules.INVALID_WIFI_RSSI))
        assertFalse(IosStatusRules.isValidWifiRssi(Int.MIN_VALUE))
        assertFalse(IosStatusRules.isValidWifiRssi(1))
    }

    @Test
    fun isEligibleWifiNetwork_rejectsVpnOverlayAndNonInternetWifi() {
        // 可正常访问网络的 Wi-Fi。
        assertTrue(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = false,
                hasNotVpnCapability = true,
                hasInternetCapability = true,
                hasTrustedCapability = true,
                hasNotRestrictedCapability = true
            )
        )
        // 运行在 Wi-Fi 上的 VPN 会继承底层传输类型。
        assertFalse(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = true,
                hasNotVpnCapability = false,
                hasInternetCapability = true,
                hasTrustedCapability = true,
                hasNotRestrictedCapability = true
            )
        )
        // 即使缺少 TRANSPORT_VPN 标记，也必须检查 NOT_VPN。
        assertFalse(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = false,
                hasNotVpnCapability = false,
                hasInternetCapability = true,
                hasTrustedCapability = true,
                hasNotRestrictedCapability = true
            )
        )
        // 本地或点对点 Wi-Fi 缺少 INTERNET 能力。
        assertFalse(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = false,
                hasNotVpnCapability = true,
                hasInternetCapability = false,
                hasTrustedCapability = true,
                hasNotRestrictedCapability = true
            )
        )
        // 受限或不受信任的 Wi-Fi。
        assertFalse(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = false,
                hasNotVpnCapability = true,
                hasInternetCapability = true,
                hasTrustedCapability = false,
                hasNotRestrictedCapability = true
            )
        )
        assertFalse(
            IosStatusRules.isEligibleWifiNetwork(
                hasWifiTransport = true,
                hasVpnTransport = false,
                hasNotVpnCapability = true,
                hasInternetCapability = true,
                hasTrustedCapability = true,
                hasNotRestrictedCapability = false
            )
        )
    }

    @Test
    fun resolveEffectiveWifiState_respectsActiveWifiAndCellularDefaultOverride() {
        assertEquals(false to 0, IosStatusRules.resolveEffectiveWifiState(emptyList(), false))
        assertEquals(true to 3, IosStatusRules.resolveEffectiveWifiState(listOf(-85, -55), false))
        assertEquals(true to 2, IosStatusRules.resolveEffectiveWifiState(listOf(-78), false))
        // 默认路由只走蜂窝时忽略未验证的残留 Wi-Fi。
        assertEquals(false to 0, IosStatusRules.resolveEffectiveWifiState(listOf(-55), true))

        assertTrue(IosStatusRules.isCellularOnlyDefaultNetwork(hasCellularTransport = true, hasWifiTransport = false))
        assertFalse(IosStatusRules.isCellularOnlyDefaultNetwork(hasCellularTransport = false, hasWifiTransport = true))
        assertFalse(IosStatusRules.isCellularOnlyDefaultNetwork(hasCellularTransport = true, hasWifiTransport = true))
        assertFalse(IosStatusRules.isCellularOnlyDefaultNetwork(hasCellularTransport = false, hasWifiTransport = false))
    }

    @Test
    fun resolveVisibleRatLabel_enforcesWifiMutualExclusionAndAirplaneSuppression() {
        val sim = SimSignalState(subId = 14, slotIndex = 0, level = 4, inService = true, isDataSim = true, ratLabel = "5G")
        val wifiOn = NetworkDisplayState(airplaneMode = false, wifiConnected = true, wifiLevel = 3, sims = listOf(sim))
        val cellularOnly = NetworkDisplayState(airplaneMode = false, wifiConnected = false, wifiLevel = 0, sims = listOf(sim))
        val airplaneOn = NetworkDisplayState(airplaneMode = true, wifiConnected = false, wifiLevel = 0, sims = listOf(sim))

        assertNull(IosStatusRules.resolveVisibleRatLabel(wifiOn))
        assertEquals("5G", IosStatusRules.resolveVisibleRatLabel(cellularOnly))
        assertNull(IosStatusRules.resolveVisibleRatLabel(cellularOnly.copy(mobileDataEnabled = false)))
        assertNull(IosStatusRules.resolveVisibleRatLabel(airplaneOn))
    }

    @Test
    fun resolveBatteryVisualTone_followsIosPriorityOrder() {
        assertEquals(
            BatteryTone.CHARGING_GREEN,
            IosStatusRules.resolveBatteryVisualTone(
                BatteryDisplayState(level = 15, pluggedIn = true, charging = true, charged = false, powerSave = true)
            )
        )
        assertEquals(
            BatteryTone.POWER_SAVE_YELLOW,
            IosStatusRules.resolveBatteryVisualTone(
                BatteryDisplayState(level = 15, pluggedIn = false, charging = false, charged = false, powerSave = true)
            )
        )
        assertEquals(
            BatteryTone.LOW_RED,
            IosStatusRules.resolveBatteryVisualTone(
                BatteryDisplayState(level = 20, pluggedIn = false, charging = false, charged = false, powerSave = false)
            )
        )
        assertEquals(
            BatteryTone.NORMAL,
            IosStatusRules.resolveBatteryVisualTone(
                BatteryDisplayState(level = 21, pluggedIn = false, charging = false, charged = false, powerSave = false)
            )
        )
    }

    @Test
    fun formatTelephonyRat_handles4gPlus5gPlusAndFallbacks() {
        assertEquals("5G+", IosStatusRules.formatTelephonyRat(13, 5))
        assertEquals("5G++", IosStatusRules.formatTelephonyRat(13, 5, carrierAggregation = true, bandwidthCount = 2))
        assertEquals("5G++", IosStatusRules.formatTelephonyRat(13, 5, bandwidthCount = 3))
        assertEquals("5G+", IosStatusRules.formatTelephonyRat(13, 4))
        assertEquals("5G", IosStatusRules.formatTelephonyRat(13, 3))
        assertEquals("5G+", IosStatusRules.formatTelephonyRat(13, 3, carrierAggregation = true))
        assertEquals("5G", IosStatusRules.formatTelephonyRat(20, 0))
        assertEquals("5G+", IosStatusRules.formatTelephonyRat(20, 0, carrierAggregation = true))
        assertEquals("5G++", IosStatusRules.formatTelephonyRat(20, 0, bandwidthCount = 3))
        assertEquals("4G++", IosStatusRules.formatTelephonyRat(13, 2))
        assertEquals("4G+", IosStatusRules.formatTelephonyRat(13, 1))
        assertEquals("4G++", IosStatusRules.formatTelephonyRat(13, 1, bandwidthCount = 3))
        assertEquals("4G", IosStatusRules.formatTelephonyRat(13, 0))
        assertEquals("4G+", IosStatusRules.formatTelephonyRat(13, 0, carrierAggregation = true))
        assertEquals("4G++", IosStatusRules.formatTelephonyRat(13, 0, bandwidthCount = 3))
        assertEquals("3G", IosStatusRules.formatTelephonyRat(10, 0))
        assertEquals("E", IosStatusRules.formatTelephonyRat(2, 0))
        assertEquals("", IosStatusRules.formatTelephonyRat(0, 0))
    }

    @Test
    fun splitRatLabel_splitsPlusDoublePlusAndLegacySuffixes() {
        assertEquals("5G" to "++", IosStatusRules.splitRatLabel("5G++"))
        assertEquals("5G" to "+", IosStatusRules.splitRatLabel("5G+"))
        assertEquals("4G" to "++", IosStatusRules.splitRatLabel("4G++"))
        assertEquals("4G" to "+", IosStatusRules.splitRatLabel("4G+"))
        assertEquals("5G" to "A", IosStatusRules.splitRatLabel("5GA"))
        assertEquals("4G" to "", IosStatusRules.splitRatLabel("4G"))
    }

    @Test
    fun resolveVoiceService_distinguishesVolteVonrAndSuppressesOnWfc() {
        assertEquals(
            VoiceServiceType.VONR,
            IosStatusRules.resolveVoiceService(IosStatusRules.IMS_TRANSPORT_WWAN, IosStatusRules.IMS_REG_TECH_NR, 20, WifiCallingMode.NONE)
        )
        assertEquals(
            VoiceServiceType.VOLTE,
            IosStatusRules.resolveVoiceService(IosStatusRules.IMS_TRANSPORT_WWAN, IosStatusRules.IMS_REG_TECH_LTE, 13, WifiCallingMode.NONE)
        )
        assertEquals(
            VoiceServiceType.VONR,
            IosStatusRules.resolveVoiceService(IosStatusRules.IMS_TRANSPORT_WWAN, null, 20, WifiCallingMode.NONE)
        )
        assertEquals(
            VoiceServiceType.VOLTE,
            IosStatusRules.resolveVoiceService(IosStatusRules.IMS_TRANSPORT_WWAN, null, 13, WifiCallingMode.NONE)
        )
        assertEquals(
            VoiceServiceType.NONE,
            IosStatusRules.resolveVoiceService(IosStatusRules.IMS_TRANSPORT_WLAN, IosStatusRules.IMS_REG_TECH_IWLAN, 20, WifiCallingMode.WIFI)
        )
        assertEquals(
            VoiceServiceType.NONE,
            IosStatusRules.resolveVoiceService(null, null, 13, WifiCallingMode.NONE)
        )

        val simVolte = SimSignalState(1, 0, 4, inService = true, isDataSim = false, ratLabel = "4G+", voiceService = VoiceServiceType.VOLTE)
        val simVonr = SimSignalState(2, 1, 4, inService = true, isDataSim = true, ratLabel = "5G++", voiceService = VoiceServiceType.VONR)
        assertEquals(
            VoiceServiceType.VONR,
            IosStatusRules.resolveVisibleVoiceService(NetworkDisplayState(sims = listOf(simVolte, simVonr)))
        )
        assertEquals(
            VoiceServiceType.NONE,
            IosStatusRules.resolveVisibleVoiceService(NetworkDisplayState(airplaneMode = true, sims = listOf(simVonr)))
        )
    }

    @Test
    fun formatNetworkSpeed_formatsCompactValueAndUnit() {
        assertEquals("0" to "KB/s", IosStatusRules.formatNetworkSpeed(0))
        assertEquals("0" to "KB/s", IosStatusRules.formatNetworkSpeed(10))
        assertEquals("0.5" to "KB/s", IosStatusRules.formatNetworkSpeed(512))
        assertEquals("1.5" to "KB/s", IosStatusRules.formatNetworkSpeed(1536))
        assertEquals("450" to "KB/s", IosStatusRules.formatNetworkSpeed(450 * 1024L))
        assertEquals("4.5" to "MB/s", IosStatusRules.formatNetworkSpeed((4.5 * 1024 * 1024).toLong()))
        assertEquals("128" to "MB/s", IosStatusRules.formatNetworkSpeed(128 * 1024 * 1024L))
        assertEquals("1.2" to "GB/s", IosStatusRules.formatNetworkSpeed((1.2 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun formatIosClockText_stripsLeadingZeroForSingleDigitHours() {
        assertEquals("3:25", IosStatusRules.formatIosClockText("03:25"))
        assertEquals("9:41", IosStatusRules.formatIosClockText("09:41"))
        assertEquals("3:25:10", IosStatusRules.formatIosClockText("03:25:10"))
        assertEquals("00:15", IosStatusRules.formatIosClockText("00:15"))
        assertEquals("12:30", IosStatusRules.formatIosClockText("12:30"))
        assertEquals("23:59", IosStatusRules.formatIosClockText("23:59"))
        assertEquals("3:25", IosStatusRules.formatIosClockText("3:25"))
    }

    @Test
    fun resolveClusterLayout_compressesGapAndPrefersSignalOverNaked5g() {
        val full = IosStatusRules.resolveClusterLayout(
            signalWidthPx = 70f,
            slot2WidthPx = 45f,
            isWifiSlot2 = false,
            normalGapPx = 23f,
            tightGapPx = 14f,
            maxAllowedWidthPx = 142
        )
        assertEquals(ClusterSlotVisibility(true, true, 23f), full)

        val tight = IosStatusRules.resolveClusterLayout(
            signalWidthPx = 70f,
            slot2WidthPx = 45f,
            isWifiSlot2 = false,
            normalGapPx = 23f,
            tightGapPx = 14f,
            maxAllowedWidthPx = 130
        )
        assertEquals(ClusterSlotVisibility(true, true, 14f), tight)

        val cellularNarrow = IosStatusRules.resolveClusterLayout(
            signalWidthPx = 70f,
            slot2WidthPx = 45f,
            isWifiSlot2 = false,
            normalGapPx = 23f,
            tightGapPx = 14f,
            maxAllowedWidthPx = 110
        )
        assertEquals(ClusterSlotVisibility(true, false, 0f), cellularNarrow)

        val wifiNarrow = IosStatusRules.resolveClusterLayout(
            signalWidthPx = 70f,
            slot2WidthPx = 63f,
            isWifiSlot2 = true,
            normalGapPx = 23f,
            tightGapPx = 14f,
            maxAllowedWidthPx = 110
        )
        assertEquals(ClusterSlotVisibility(false, true, 0f), wifiNarrow)

        val hidden = IosStatusRules.resolveClusterLayout(
            signalWidthPx = 70f,
            slot2WidthPx = 45f,
            isWifiSlot2 = false,
            normalGapPx = 23f,
            tightGapPx = 14f,
            maxAllowedWidthPx = 40
        )
        assertEquals(ClusterSlotVisibility(false, false, 0f), hidden)
    }

    // 实测屏宽 1440 px，挖孔横坐标为 679 至 761 px。计时器和路线提示的岛宽分别约为 604 和 1140 px。
    @Test
    fun iosEarsPx_idleUsesVirtualIphoneIsland() {
        // 虚拟岛宽 125 pt，时钟和右侧图标组中心分别位于屏宽的 18.35% 和 81.53%。
        val e = IosStatusRules.iosEarsPx(1440, 679f, 761f)
        assertEquals(264.2f, (e[0] + e[1]) / 2f, 0.1f)
        assertEquals(1174.0f, (e[2] + e[3]) / 2f, 0.1f)
        val tiny = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 50f)
        assertEquals(e.toList(), tiny.toList())
    }

    @Test
    fun iosEarsPx_shrinksWithIslandSoGroupsRecenterOrDrop() {
        val timer = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 604f)
        assertEquals(389.3f, timer[1], 0.1f)
        assertEquals(1050.7f, timer[2], 0.1f)
        assertTrue(timer[3] - timer[2] >= 287f) // 仍能容下 287 px 宽的图标组，只需重新居中。
        assertTrue(timer[1] - timer[0] >= 162f) // 时钟文字仍放得下。
        val route = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 1140f)
        assertFalse(route[1] - route[0] >= 162f) // 空间不足时淡出时钟。
    }

    @Test
    fun resolveLeadingAccessory_keepsSilentAndVibrateStockAndShowsFocus() {
        assertEquals(LeadingAccessory.NONE, IosStatusRules.resolveLeadingAccessory(NetworkDisplayState()))
        assertEquals(
            LeadingAccessory.NONE,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(vibrateOn = true))
        )
        assertEquals(
            LeadingAccessory.NONE,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(silentOn = true))
        )
        assertEquals(
            LeadingAccessory.NONE,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(silentOn = true, vibrateOn = true))
        )
        assertEquals(
            LeadingAccessory.FOCUS,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(focusOn = true))
        )
        assertEquals(
            LeadingAccessory.FOCUS,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(focusOn = true, silentOn = true, vibrateOn = true))
        )
    }

    @Test
    fun formatControlCenterCarrier_normalizesEmergencyOnlyToNoService() {
        val emergency = SimSignalState(
            subId = 2,
            slotIndex = 1,
            level = 3,
            inService = true,
            isDataSim = false,
            ratLabel = "",
            carrierName = "只能拨打紧急呼救电话"
        )
        assertTrue(IosStatusRules.isEmergencyOrNoServiceLabel("只能拨打紧急呼救电话"))
        assertTrue(IosStatusRules.isEmergencyOrNoServiceLabel("Emergency calls only"))
        assertFalse(IosStatusRules.isEmergencyOrNoServiceLabel("中国电信"))
        assertEquals("No Service", IosStatusRules.formatControlCenterCarrier(emergency))
        assertFalse(IosStatusRules.isSimEffectivelyInService(emergency))

        val normal = emergency.copy(carrierName = "中国电信")
        assertEquals("中国电信", IosStatusRules.formatControlCenterCarrier(normal))
        assertTrue(IosStatusRules.isSimEffectivelyInService(normal))
    }

    @Test
    fun iosEarsPx_landscapeDisablesVirtualIslandAndPreservesPortraitPtScale() {
        val e = IosStatusRules.iosEarsPx(
            screenWidthPx = 3168,
            cutoutLeftPx = 1584f,
            cutoutRightPx = 1584f,
            useVirtualIsland = false,
            baseWidthPx = 1440
        )
        val pt = 1440f / 402f
        assertEquals(17f * pt, e[0], 0.1f)
        assertEquals(1584f - 8f * pt, e[1], 0.1f)
        assertEquals(1584f + 8f * pt, e[2], 0.1f)
        assertEquals(3168f - 18f * pt, e[3], 0.1f)
    }

    @Test
    fun resolveWifiCallingMode_distinguishesIwlanCrossSimCellularAndFallback() {
        // 通过 IWLAN 使用 Wi-Fi 通话。
        assertEquals(
            WifiCallingMode.WIFI,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = IosStatusRules.IMS_TRANSPORT_WLAN,
                imsAttributeFlags = 0,
                imsRegistrationTech = IosStatusRules.IMS_REG_TECH_IWLAN,
                vivoVowifi = false
            )
        )
        // 根据公开标志 ATTR_EPDG_OVER_CELL_INTERNET 识别跨卡备用通话。
        assertEquals(
            WifiCallingMode.CELLULAR_DATA,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = IosStatusRules.IMS_TRANSPORT_WLAN,
                imsAttributeFlags = IosStatusRules.IMS_ATTR_EPDG_OVER_CELL_INTERNET,
                imsRegistrationTech = null,
                vivoVowifi = true
            )
        )
        // 根据注册技术识别跨卡备用通话。
        assertEquals(
            WifiCallingMode.CELLULAR_DATA,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = IosStatusRules.IMS_TRANSPORT_WLAN,
                imsAttributeFlags = 0,
                imsRegistrationTech = IosStatusRules.IMS_REG_TECH_CROSS_SIM,
                vivoVowifi = false
            )
        )
        // 明确的蜂窝 IMS 注册状态优先于未及时更新的系统标志。
        assertEquals(
            WifiCallingMode.NONE,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = IosStatusRules.IMS_TRANSPORT_WWAN,
                imsAttributeFlags = 0,
                imsRegistrationTech = IosStatusRules.IMS_REG_TECH_LTE,
                vivoVowifi = true
            )
        )
        // IMS 回调缺少有效注册快照时，采用系统 VoWiFi 状态。
        assertEquals(
            WifiCallingMode.WIFI,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = null,
                imsAttributeFlags = 0,
                imsRegistrationTech = null,
                vivoVowifi = true
            )
        )
        assertEquals(
            WifiCallingMode.NONE,
            IosStatusRules.resolveWifiCallingMode(
                imsTransportType = null,
                imsAttributeFlags = 0,
                imsRegistrationTech = null,
                vivoVowifi = false
            )
        )
    }

    @Test
    fun resolveCarrierName_prefersSimOperatorOverGenericPlaceholderAndStripsSuffixes() {
        // 境外卡没有蜂窝服务，卡槽显示 SIM 2，但仍可从卡上读取运营商名称。
        assertEquals(
            "T-Mobile",
            IosStatusRules.resolveCarrierName(
                carrierName = "无服务",
                networkOperatorName = "",
                simOperatorName = "T-Mobile",
                simCarrierIdName = "T-Mobile - US",
                displayName = "SIM 2"
            )
        )
        // simOperatorName 为空时，去掉 simCarrierIdName 的国家后缀。
        assertEquals(
            "T-Mobile",
            IosStatusRules.resolveCarrierName(
                carrierName = "无服务",
                networkOperatorName = "",
                simOperatorName = "",
                simCarrierIdName = "T-Mobile - US",
                displayName = "SIM 2"
            )
        )
        // 去掉当前运营商名称中配置附带的 Wi-Fi 通话后缀。
        assertEquals(
            "T-Mobile",
            IosStatusRules.resolveCarrierName(
                carrierName = "T-Mobile Wi-Fi Calling",
                networkOperatorName = "",
                simOperatorName = "T-Mobile",
                simCarrierIdName = null,
                displayName = "SIM 2"
            )
        )
        assertEquals("Ultra", IosStatusRules.stripWifiCallingSuffix("Ultra Wi-Fi"))
        assertEquals("中国移动", IosStatusRules.stripWifiCallingSuffix("中国移动 WLAN通话"))
        assertEquals("Wi-Fi Calling", IosStatusRules.stripWifiCallingSuffix("Wi-Fi Calling"))
    }

    @Test
    fun formatControlCenterCarrier_formatsIosWifiCallingAndBackupCallingWithoutDoubling() {
        val oosWfc = SimSignalState(
            subId = 12,
            slotIndex = 1,
            level = 0,
            inService = false,
            isDataSim = false,
            ratLabel = "",
            carrierName = "T-Mobile",
            wifiCallingMode = WifiCallingMode.WIFI
        )
        assertEquals("T-Mobile Wi-Fi", IosStatusRules.formatControlCenterCarrier(oosWfc))
        assertEquals("T-Mobile Wi-Fi", IosStatusRules.resolveKeyguardWifiCallingText(oosWfc))
        // 蜂窝无服务时信号柱仍保持零格。
        assertFalse(IosStatusRules.isSimEffectivelyInService(oosWfc))

        // 系统名称已有 Wi-Fi 后缀时避免重复拼接。
        val preSuffixed = oosWfc.copy(carrierName = "T-Mobile Wi-Fi Calling")
        assertEquals("T-Mobile Wi-Fi", IosStatusRules.formatControlCenterCarrier(preSuffixed))

        // Cross-SIM backup calling.
        val crossSim = oosWfc.copy(wifiCallingMode = WifiCallingMode.CELLULAR_DATA)
        assertEquals("T-Mobile using Cellular Data", IosStatusRules.formatControlCenterCarrier(crossSim))
        assertEquals("T-Mobile using Cellular Data", IosStatusRules.resolveKeyguardWifiCallingText(crossSim))

        // Restore "No Service" and remove keyguard override when Wi-Fi Calling drops with no cellular service.
        val oosNoWfc = oosWfc.copy(wifiCallingMode = WifiCallingMode.NONE)
        assertEquals("No Service", IosStatusRules.formatControlCenterCarrier(oosNoWfc))
        assertNull(IosStatusRules.resolveKeyguardWifiCallingText(oosNoWfc))
    }

    @Test
    fun resolveControlCenterRows_handlesAirplaneModeWithAndWithoutWifiCalling() {
        val ctcc = SimSignalState(
            subId = 11,
            slotIndex = 0,
            level = 4,
            inService = true,
            isDataSim = true,
            ratLabel = "5G",
            carrierName = "中国电信",
            wifiCallingMode = WifiCallingMode.NONE
        )
        val tmoWfc = SimSignalState(
            subId = 12,
            slotIndex = 1,
            level = 0,
            inService = false,
            isDataSim = false,
            ratLabel = "",
            carrierName = "T-Mobile",
            wifiCallingMode = WifiCallingMode.WIFI
        )

        // Row 1 shows data SIM, row 2 shows secondary SIM with Wi-Fi Calling.
        val normalRows = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = false, wifiConnected = true, wifiLevel = 3, sims = listOf(ctcc, tmoWfc))
        )
        assertEquals(2, normalRows.size)
        assertEquals(ControlCenterLeadingIcon.SIGNAL_BARS, normalRows[0].leadingIcon)
        assertEquals("P", normalRows[0].badge)
        assertEquals("中国电信", normalRows[0].text)
        assertEquals(ControlCenterLeadingIcon.SIGNAL_BARS, normalRows[1].leadingIcon)
        assertEquals("S", normalRows[1].badge)
        assertEquals("T-Mobile Wi-Fi", normalRows[1].text)

        // Airplane mode with no active Wi-Fi Calling shows airplane glyph + "Airplane Mode".
        val airplanePlain = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = true, wifiConnected = false, sims = listOf(ctcc))
        )
        assertEquals(1, airplanePlain.size)
        assertEquals(ControlCenterLeadingIcon.AIRPLANE, airplanePlain[0].leadingIcon)
        assertNull(airplanePlain[0].badge)
        assertEquals("Airplane Mode", airplanePlain[0].text)

        // Airplane mode with active Wi-Fi Calling keeps the secondary SIM beside the airplane glyph.
        val airplaneWfc = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = true, wifiConnected = true, wifiLevel = 3, sims = listOf(ctcc, tmoWfc))
        )
        assertEquals(1, airplaneWfc.size)
        assertEquals(ControlCenterLeadingIcon.AIRPLANE, airplaneWfc[0].leadingIcon)
        assertEquals("S", airplaneWfc[0].badge)
        assertEquals("T-Mobile Wi-Fi", airplaneWfc[0].text)
    }

    @Test
    fun selectWifiCallingTargetSim_neverSelectsNonWfcPrimarySim() {
        val ctcc = SimSignalState(
            subId = 11,
            slotIndex = 0,
            level = 4,
            inService = true,
            isDataSim = true,
            ratLabel = "5G",
            carrierName = "中国电信",
            wifiCallingMode = WifiCallingMode.NONE
        )
        val tmoUnregistered = SimSignalState(
            subId = 12,
            slotIndex = 1,
            level = 0,
            inService = false,
            isDataSim = false,
            ratLabel = "",
            carrierName = "T-Mobile",
            wifiCallingMode = WifiCallingMode.NONE
        )

        assertEquals(
            tmoUnregistered,
            IosStatusRules.selectWifiCallingTargetSim(listOf(ctcc, tmoUnregistered), setOf(12))
        )
        assertNull(IosStatusRules.selectWifiCallingTargetSim(listOf(ctcc, tmoUnregistered), emptySet()))
        val ctccActiveWfc = ctcc.copy(wifiCallingMode = WifiCallingMode.WIFI)
        assertEquals(
            tmoUnregistered,
            IosStatusRules.selectWifiCallingTargetSim(listOf(ctccActiveWfc, tmoUnregistered), setOf(11, 12))
        )
    }

    @Test
    fun resolveWifiCallingTileUi_formatsAllTileStatesAccurately() {
        val kicking1 = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(kicking = true, kickStage = 1, targetSubId = 12, carrierLabel = "T-Mobile", synced = true)
        )
        assertEquals(WfcTileVisualState.KICKING, kicking1.visualState)
        assertEquals("Enabling…", kicking1.label)
        assertEquals("Enabling…", kicking1.subtitle)

        val kicking2 = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(kicking = true, kickStage = 2, targetSubId = 12, carrierLabel = "T-Mobile", synced = true)
        )
        assertEquals(WfcTileVisualState.KICKING, kicking2.visualState)
        assertEquals("Re-registering…", kicking2.label)
        assertEquals("Re-registering…", kicking2.subtitle)

        val active = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = true, targetSubId = 12, carrierLabel = "T-Mobile Wi-Fi", wifiConnected = true, synced = true, forced = true)
        )
        assertEquals(WfcTileVisualState.ACTIVE, active.visualState)
        assertEquals("Wi-Fi Calling", active.label)
        assertEquals("T-Mobile Wi-Fi", active.subtitle)

        val registeredNotForced = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = true, targetSubId = 12, carrierLabel = "T-Mobile Wi-Fi", wifiConnected = true, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, registeredNotForced.visualState)
        assertEquals("T-Mobile Wi-Fi", registeredNotForced.subtitle)

        val forcedPending = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 12, carrierLabel = "T-Mobile", wifiConnected = true, synced = true, forced = true)
        )
        assertEquals(WfcTileVisualState.ACTIVE, forcedPending.visualState)
        assertEquals("Wi-Fi Calling", forcedPending.label)
        assertEquals("T-Mobile · Not registered", forcedPending.subtitle)

        val partialActive = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(
                active = true,
                hasUnregisteredWfcSim = true,
                targetSubId = 9,
                carrierLabel = "Vodafone",
                wifiConnected = true,
                synced = true
            )
        )
        assertEquals(WfcTileVisualState.INACTIVE, partialActive.visualState)
        assertEquals("Wi-Fi Calling", partialActive.label)
        assertEquals("Vodafone · Not registered", partialActive.subtitle)

        val inactive = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 12, carrierLabel = "T-Mobile", wifiConnected = true, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, inactive.visualState)
        assertEquals("Wi-Fi Calling", inactive.label)
        assertEquals("T-Mobile · Not registered", inactive.subtitle)

        val waitingWifi = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 9, carrierLabel = "Vodafone", wifiConnected = false, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, waitingWifi.visualState)
        assertEquals("No Wi-Fi", waitingWifi.label)
        assertEquals("Vodafone · No Wi-Fi", waitingWifi.subtitle)

        val retryHint = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(
                active = false,
                targetSubId = 12,
                carrierLabel = "T-Mobile",
                lastResult = "Not registered",
                wifiConnected = true,
                synced = true,
                forced = true
            )
        )
        assertEquals(WfcTileVisualState.ACTIVE, retryHint.visualState)
        assertEquals("Not registered", retryHint.label)
        assertEquals("Not registered", retryHint.subtitle)

        val inCallSkip = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(
                active = false,
                targetSubId = 12,
                carrierLabel = "T-Mobile",
                lastResult = "Skipped during active call",
                wifiConnected = true,
                synced = true
            )
        )
        assertEquals("In-call skip", inCallSkip.label)

        val unsynced = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = -1, synced = false)
        )
        assertEquals(WfcTileVisualState.INACTIVE, unsynced.visualState)
        assertEquals("Wi-Fi Calling", unsynced.label)
        assertEquals("Tap to enable", unsynced.subtitle)

        val unavailable = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = -1, synced = true)
        )
        assertEquals(WfcTileVisualState.UNAVAILABLE, unavailable.visualState)
        assertEquals("Wi-Fi Calling", unavailable.label)
        assertEquals("Disabled", unavailable.subtitle)
    }

    @Test
    fun resolveHomeCarrierName_andRoamingWfc_usesHomeCarrierInsteadOfVisitedNetwork() {
        assertEquals(
            "Vodafone",
            IosStatusRules.resolveHomeCarrierName(
                simOperatorName = "",
                simCarrierIdName = "Vodafone - DE",
                wfcSpnName = "Vodafone WiFi calling",
                displayName = "Vodafone.de"
            )
        )
        assertEquals(
            "Vodafone",
            IosStatusRules.resolveHomeCarrierName(
                simOperatorName = "",
                simCarrierIdName = "",
                wfcSpnName = "Vodafone WiFi calling",
                displayName = "SIM 2"
            )
        )

        val roamingCellular = SimSignalState(
            subId = 9,
            slotIndex = 1,
            level = 4,
            inService = true,
            isDataSim = false,
            ratLabel = "4G",
            carrierName = "中国移动",
            homeCarrierName = "Vodafone",
            wifiCallingMode = WifiCallingMode.NONE
        )
        assertEquals("中国移动", IosStatusRules.formatControlCenterCarrier(roamingCellular))

        val roamingWfc = roamingCellular.copy(wifiCallingMode = WifiCallingMode.WIFI)
        assertEquals("Vodafone Wi-Fi", IosStatusRules.formatControlCenterCarrier(roamingWfc))
        assertEquals("Vodafone Wi-Fi", IosStatusRules.resolveKeyguardWifiCallingText(roamingWfc))

        val roamingCrossSim = roamingCellular.copy(wifiCallingMode = WifiCallingMode.CELLULAR_DATA)
        assertEquals("Vodafone using Cellular Data", IosStatusRules.formatControlCenterCarrier(roamingCrossSim))
    }

    @Test
    fun resolveTrailingGroupPlacement_staysFlushWithStockAndClearsWideningIslands() {
        // Screen 1440 px, cutout 679..761 px, top bar right 1360 px (stock bar.paddingEnd = 80 px).
        val idleEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 0f)
        val maxShift = (idleEars[3] - 1360f).coerceAtLeast(0f) // ~15.5 px to reach 18 pt from screen edge.
        val idle = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = idleEars[2],
            earEndPx = idleEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift,
            stockPaddingEndPx = 0
        )
        assertEquals(0, idle.paddingEndPx)
        assertEquals(0f, idle.extraBatteryShiftPx, 0.01f)

        // Small single-SIM / battery-only cluster must also remain flush at stock right edge.
        val batteryOnly = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = idleEars[2],
            earEndPx = idleEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 0f,
            maxExtraRightShiftPx = maxShift,
            stockPaddingEndPx = 0
        )
        assertEquals(0, batteryOnly.paddingEndPx)
        assertEquals(0f, batteryOnly.extraBatteryShiftPx, 0.01f)

        // Timer island (604 px) still fits without moving from stock padding.
        val timerEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 604f)
        val timer = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = timerEars[2],
            earEndPx = timerEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift,
            stockPaddingEndPx = 0
        )
        assertEquals(0, timer.paddingEndPx)
        assertEquals(0f, timer.extraBatteryShiftPx, 0.01f)

        // Wide island (860 px) encroaches slightly; group shifts right just enough to clear it.
        val wideEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 860f)
        val wide = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = wideEars[2],
            earEndPx = wideEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 83f,
            fullClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift,
            stockPaddingEndPx = 0
        )
        val wideBatteryRight = 1360f - wide.paddingEndPx + wide.extraBatteryShiftPx
        assertTrue(wideBatteryRight >= 1360f)
        assertTrue(wideBatteryRight - 100f - 83f >= wideEars[2] - 1f)

        // Ultra-wide island (1120 px) hides cluster and shifts battery to 18 pt from edge.
        val ultraEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 1120f)
        val ultra = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = ultraEars[2],
            earEndPx = ultraEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 0f,
            fullClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift,
            stockPaddingEndPx = 0
        )
        assertEquals(0, ultra.paddingEndPx)
        assertEquals(maxShift, ultra.extraBatteryShiftPx, 0.05f)
        assertTrue(1360f + ultra.extraBatteryShiftPx - 100f >= 1275f)

        // Keyguard bar (right edge 1440 px, stock sbContents.paddingEnd = 80 px) keeps stock 80 px padding.
        val kgIdle = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = idleEars[2],
            earEndPx = idleEars[3],
            barRightPx = 1440f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = 0f,
            stockPaddingEndPx = 80
        )
        assertEquals(80, kgIdle.paddingEndPx)
        assertEquals(0f, kgIdle.extraBatteryShiftPx, 0.01f)

        // Across all island widths, never shift left of stock (1360 px) and always stay clear of the island.
        for (islandW in listOf(0, 400, 604, 720, 860, 960, 1040, 1120, 1160)) {
            val e = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = islandW.toFloat())
            val maxCluster = (e[3] - e[2] - 100f).toInt().coerceAtLeast(0)
            val drawnCluster = when {
                maxCluster >= 188 -> 188f
                maxCluster >= 83 -> 83f
                else -> 0f
            }
            val p = IosStatusRules.resolveTrailingGroupPlacement(
                earStartPx = e[2],
                earEndPx = e[3],
                barRightPx = 1360f,
                batteryWidthPx = 100f,
                drawnClusterWidthPx = drawnCluster,
                fullClusterWidthPx = 188f,
                maxExtraRightShiftPx = maxShift,
                stockPaddingEndPx = 0
            )
            val batteryRight = 1360f - p.paddingEndPx + p.extraBatteryShiftPx
            assertTrue(
                "Battery shifted inside stock right edge at islandW=$islandW ($batteryRight < 1360)",
                batteryRight >= 1360f - 0.5f
            )
            if (maxOf(1360f, e[3]) - e[2] >= 100f + drawnCluster) {
                assertTrue(
                    "Trailing group overlapped island at islandW=$islandW (${batteryRight - 100f - drawnCluster} < ${e[2]})",
                    batteryRight - 100f - drawnCluster >= e[2] - 1f
                )
            }
            assertTrue(
                "Battery exceeded outer bound at islandW=$islandW ($batteryRight > ${maxOf(1360f, e[3])})",
                batteryRight <= maxOf(1360f, e[3]) + 0.5f
            )
        }
    }
}
