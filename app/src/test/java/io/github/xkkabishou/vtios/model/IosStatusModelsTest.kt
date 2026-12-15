package io.github.xkkabishou.vtios.model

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
    fun formatTelephonyRat_handles5gPlusAndFallbacks() {
        assertEquals("5GA", IosStatusRules.formatTelephonyRat(13, 5))
        assertEquals("5G", IosStatusRules.formatTelephonyRat(13, 3))
        assertEquals("5G", IosStatusRules.formatTelephonyRat(20, 0))
        assertEquals("4G", IosStatusRules.formatTelephonyRat(13, 0))
        assertEquals("3G", IosStatusRules.formatTelephonyRat(10, 0))
        assertEquals("E", IosStatusRules.formatTelephonyRat(2, 0))
        assertEquals("", IosStatusRules.formatTelephonyRat(0, 0))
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
    fun resolveLeadingAccessory_prioritizesFocusOverSilentLikeDynamicIsland() {
        assertEquals(LeadingAccessory.NONE, IosStatusRules.resolveLeadingAccessory(NetworkDisplayState()))
        assertEquals(
            LeadingAccessory.SILENT,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(silentOn = true))
        )
        assertEquals(
            LeadingAccessory.FOCUS,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(focusOn = true))
        )
        assertEquals(
            LeadingAccessory.FOCUS,
            IosStatusRules.resolveLeadingAccessory(NetworkDisplayState(focusOn = true, silentOn = true))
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
        assertEquals("无服务", IosStatusRules.formatControlCenterCarrier(emergency))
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

        // 跨卡备用通话。
        val crossSim = oosWfc.copy(wifiCallingMode = WifiCallingMode.CELLULAR_DATA)
        assertEquals("T-Mobile 使用蜂窝数据", IosStatusRules.formatControlCenterCarrier(crossSim))
        assertEquals("T-Mobile 使用蜂窝数据", IosStatusRules.resolveKeyguardWifiCallingText(crossSim))

        // 无蜂窝服务且 Wi-Fi 通话掉线时恢复“无服务”，并移除锁屏名称覆盖。
        val oosNoWfc = oosWfc.copy(wifiCallingMode = WifiCallingMode.NONE)
        assertEquals("无服务", IosStatusRules.formatControlCenterCarrier(oosNoWfc))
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

        // 普通双卡布局的第一行显示数据卡，第二行显示开启 Wi-Fi 通话的副卡。
        val normalRows = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = false, wifiConnected = true, wifiLevel = 3, sims = listOf(ctcc, tmoWfc))
        )
        assertEquals(2, normalRows.size)
        assertEquals(ControlCenterLeadingIcon.SIGNAL_BARS, normalRows[0].leadingIcon)
        assertEquals("主号", normalRows[0].badge)
        assertEquals("中国电信", normalRows[0].text)
        assertEquals(ControlCenterLeadingIcon.SIGNAL_BARS, normalRows[1].leadingIcon)
        assertEquals("副号", normalRows[1].badge)
        assertEquals("T-Mobile Wi-Fi", normalRows[1].text)

        // 飞行模式下没有活动的 Wi-Fi 通话，只显示飞机图标与“飞行模式”。
        val airplanePlain = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = true, wifiConnected = false, sims = listOf(ctcc))
        )
        assertEquals(1, airplanePlain.size)
        assertEquals(ControlCenterLeadingIcon.AIRPLANE, airplanePlain[0].leadingIcon)
        assertNull(airplanePlain[0].badge)
        assertEquals("飞行模式", airplanePlain[0].text)

        // 飞行模式下副卡已注册 Wi-Fi 通话，在飞机图标旁显示副号及其运营商。
        val airplaneWfc = IosStatusRules.resolveControlCenterRows(
            NetworkDisplayState(airplaneMode = true, wifiConnected = true, wifiLevel = 3, sims = listOf(ctcc, tmoWfc))
        )
        assertEquals(1, airplaneWfc.size)
        assertEquals(ControlCenterLeadingIcon.AIRPLANE, airplaneWfc[0].leadingIcon)
        assertEquals("副号", airplaneWfc[0].badge)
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

        // 即使卡槽 0 是数据卡，也要选中开启 Wi-Fi 通话的那张卡。
        assertEquals(
            tmoUnregistered,
            IosStatusRules.selectWifiCallingTargetSim(listOf(ctcc, tmoUnregistered), setOf(12))
        )
        // 两张卡都未启用 Wi-Fi 通话时返回 null。
        assertNull(IosStatusRules.selectWifiCallingTargetSim(listOf(ctcc, tmoUnregistered), emptySet()))
        // 优先处理已开启 Wi-Fi 通话但尚未注册的卡。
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
        assertEquals("正在拉取…", kicking1.label)
        assertEquals("正在拉取…", kicking1.subtitle)

        val kicking2 = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(kicking = true, kickStage = 2, targetSubId = 12, carrierLabel = "T-Mobile", synced = true)
        )
        assertEquals(WfcTileVisualState.KICKING, kicking2.visualState)
        assertEquals("重新注册…", kicking2.label)
        assertEquals("重新注册…", kicking2.subtitle)

        // 磁贴的亮起状态应与“仅 Wi-Fi”开关 forced 一致。
        val active = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = true, targetSubId = 12, carrierLabel = "T-Mobile Wi-Fi", wifiConnected = true, synced = true, forced = true)
        )
        assertEquals(WfcTileVisualState.ACTIVE, active.visualState)
        assertEquals("Wi-Fi 通话", active.label)
        assertEquals("T-Mobile Wi-Fi", active.subtitle)

        // 已注册但未强制“仅 Wi-Fi”时，显示注册状态并保持开关关闭。
        val registeredNotForced = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = true, targetSubId = 12, carrierLabel = "T-Mobile Wi-Fi", wifiConnected = true, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, registeredNotForced.visualState)
        assertEquals("T-Mobile Wi-Fi", registeredNotForced.subtitle)

        // 启用“仅 Wi-Fi”后即使还在等待注册也应保持开关开启。
        val forcedPending = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 12, carrierLabel = "T-Mobile", wifiConnected = true, synced = true, forced = true)
        )
        assertEquals(WfcTileVisualState.ACTIVE, forcedPending.visualState)
        assertEquals("Wi-Fi 通话", forcedPending.label)
        assertEquals("T-Mobile · 未注册", forcedPending.subtitle)

        // 一张卡注册后，另一张已开启 Wi-Fi 通话但尚未注册的卡仍可操作。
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
        assertEquals("Wi-Fi 通话", partialActive.label)
        assertEquals("Vodafone · 未注册", partialActive.subtitle)

        val inactive = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 12, carrierLabel = "T-Mobile", wifiConnected = true, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, inactive.visualState)
        assertEquals("Wi-Fi 通话", inactive.label)
        assertEquals("T-Mobile · 未注册", inactive.subtitle)

        val waitingWifi = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = 9, carrierLabel = "Vodafone", wifiConnected = false, synced = true)
        )
        assertEquals(WfcTileVisualState.INACTIVE, waitingWifi.visualState)
        assertEquals("待连 Wi-Fi", waitingWifi.label)
        assertEquals("Vodafone · 待联网", waitingWifi.subtitle)

        val retryHint = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(
                active = false,
                targetSubId = 12,
                carrierLabel = "T-Mobile",
                lastResult = "未挂上",
                wifiConnected = true,
                synced = true,
                forced = true
            )
        )
        assertEquals(WfcTileVisualState.ACTIVE, retryHint.visualState)
        assertEquals("未挂上", retryHint.label)
        assertEquals("未挂上", retryHint.subtitle)

        val inCallSkip = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(
                active = false,
                targetSubId = 12,
                carrierLabel = "T-Mobile",
                lastResult = "通话中跳过重新注册",
                wifiConnected = true,
                synced = true
            )
        )
        assertEquals("通话中跳过", inCallSkip.label)

        val unsynced = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = -1, synced = false)
        )
        assertEquals(WfcTileVisualState.INACTIVE, unsynced.visualState)
        assertEquals("Wi-Fi 通话", unsynced.label)
        assertEquals("点此拉取", unsynced.subtitle)

        val unavailable = IosStatusRules.resolveWifiCallingTileUi(
            WifiCallingTileState(active = false, targetSubId = -1, synced = true)
        )
        assertEquals(WfcTileVisualState.UNAVAILABLE, unavailable.visualState)
        assertEquals("Wi-Fi 通话", unavailable.label)
        assertEquals("未启用", unavailable.subtitle)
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
        assertEquals("Vodafone 使用蜂窝数据", IosStatusRules.formatControlCenterCarrier(roamingCrossSim))
    }

    @Test
    fun resolveTrailingGroupPlacement_staysClearOfWideningIslandsAndNeverShiftsLeft() {
        // 实测屏宽 1440 px，挖孔范围为 679 至 761 px。状态栏右缘为 1360 px，电池宽 100 px，网络区宽 188 px。
        val idleEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 0f)
        val maxShift = (idleEars[3] - 1360f).coerceAtLeast(0f) // 右移约 15.5 px 后到达距右边缘 18 pt 的位置。
        val idle = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = idleEars[2],
            earEndPx = idleEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift
        )
        assertEquals(42, idle.paddingEndPx)
        assertEquals(0f, idle.extraBatteryShiftPx, 0.01f)

        // 岛宽 604 px 时仍能容下全部图标，图标组向右侧可用区边缘平移。
        val timerEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 604f)
        val timer = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = timerEars[2],
            earEndPx = timerEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift
        )
        assertTrue(timer.paddingEndPx < idle.paddingEndPx)
        assertEquals(0f, timer.extraBatteryShiftPx, 0.01f)

        // 岛宽 860 px 时只显示一个图标，Wi-Fi 宽 63 px，间隔 20 px。
        val wideEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 860f)
        val wide = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = wideEars[2],
            earEndPx = wideEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 83f,
            fullClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift
        )
        val wideBatteryRight = 1360f - wide.paddingEndPx + wide.extraBatteryShiftPx
        assertTrue(wideBatteryRight >= 1360f - idle.paddingEndPx)
        assertTrue(wideBatteryRight - 100f - 83f >= wideEars[2] - 1f)

        // 岛宽 1120 px 时网络区完全隐藏，电池移至距右边缘 18 pt 的位置，约为 1375.5 px。
        val ultraEars = IosStatusRules.iosEarsPx(1440, 679f, 761f, islandWidthPx = 1120f)
        val ultra = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = ultraEars[2],
            earEndPx = ultraEars[3],
            barRightPx = 1360f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 0f,
            fullClusterWidthPx = 188f,
            maxExtraRightShiftPx = maxShift
        )
        assertEquals(0, ultra.paddingEndPx)
        assertEquals(maxShift, ultra.extraBatteryShiftPx, 0.05f)
        assertTrue(1360f + ultra.extraBatteryShiftPx - 100f >= 1275f) // 必须留在原子岛右缘 1280 px 以外。

        // 锁屏状态栏右缘已在 1440 px，超过可用区终点 1375.5 px，电池无需额外右移。
        val kgIdle = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = idleEars[2],
            earEndPx = idleEars[3],
            barRightPx = 1440f,
            batteryWidthPx = 100f,
            drawnClusterWidthPx = 188f,
            maxExtraRightShiftPx = 0f
        )
        assertEquals(122, kgIdle.paddingEndPx)
        assertEquals(0f, kgIdle.extraBatteryShiftPx, 0.01f)

        // 岛宽由 0 增至 1160 px 时，电池左缘应单调右移，避免缩回岛下。
        var prevBatteryRight = 1360f - idle.paddingEndPx + idle.extraBatteryShiftPx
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
                maxExtraRightShiftPx = maxShift
            )
            val batteryRight = 1360f - p.paddingEndPx + p.extraBatteryShiftPx
            assertTrue(
                "Battery shifted left at islandW=$islandW ($batteryRight < $prevBatteryRight)",
                batteryRight >= prevBatteryRight - 0.5f
            )
            prevBatteryRight = maxOf(prevBatteryRight, batteryRight)
        }
    }
}
