package io.github.lyfofashu05.statusos.model

/** 用纯 Kotlin 表达状态栏数据、布局和配色，便于脱离 Android 环境测试。 */
enum class WifiCallingMode {
    NONE,
    WIFI,
    CELLULAR_DATA
}

enum class WfcTileVisualState {
    ACTIVE,
    KICKING,
    INACTIVE,
    UNAVAILABLE
}

data class WifiCallingTileState(
    val active: Boolean = false,
    val kicking: Boolean = false,
    val kickStage: Int = 0,
    val targetSubId: Int = -1,
    val carrierLabel: String = "",
    val lastResult: String = "",
    val wifiConnected: Boolean = false,
    val hasUnregisteredWfcSim: Boolean = false,
    val synced: Boolean = false,
    /** 磁贴将目标 SIM 卡的通话偏好固定为“仅 Wi-Fi”时为真。 */
    val forced: Boolean = false
)

data class TrailingGroupPlacement(
    val paddingEndPx: Int,
    val extraBatteryShiftPx: Float
)

data class WfcTilePresentation(
    val visualState: WfcTileVisualState,
    val label: String,
    val subtitle: String
)

enum class ControlCenterLeadingIcon {
    NONE,
    SIGNAL_BARS,
    AIRPLANE
}

data class ControlCenterRow(
    val leadingIcon: ControlCenterLeadingIcon,
    val sim: SimSignalState?,
    val badge: String?,
    val text: String
)

enum class VoiceServiceType {
    NONE,
    VOLTE,
    VONR,
    VOWIFI
}

data class SimSignalState(
    val subId: Int,
    val slotIndex: Int,
    val level: Int,
    val inService: Boolean,
    val isDataSim: Boolean,
    val ratLabel: String,
    val carrierName: String = "",
    val wifiCallingMode: WifiCallingMode = WifiCallingMode.NONE,
    val homeCarrierName: String = "",
    val networkType: Int = 0,
    val carrierAggregation: Boolean = false,
    val bandwidthCount: Int = 0,
    val voiceService: VoiceServiceType = VoiceServiceType.NONE,
    val voiceNetworkType: Int = 0,
    val nrVopsSupported: Boolean = false
)

data class ClusterSlotVisibility(
    val showSignal: Boolean,
    val showSlot2: Boolean,
    val gapPx: Float
)

data class NetworkDisplayState(
    val airplaneMode: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiLevel: Int = 0,
    val wifiSsid: String = "",
    val sims: List<SimSignalState> = emptyList(),
    val vpnActive: Boolean = false,
    /** Focus / DND moon indicator shown next to the clock and on row 2 in Control Center. */
    val focusOn: Boolean = false,
    /** Silent bell-slash indicator shown next to the clock when ringer mode is SILENT. */
    val silentOn: Boolean = false,
    /** Vibrate icon shown next to the clock when ringer mode is VIBRATE. */
    val vibrateOn: Boolean = false,
    /** Combined RX+TX network speed in bytes/sec, or negative when hidden/unavailable. */
    val networkSpeedBytesPerSec: Long = -1L,
    /** False when mobile data is turned off; hides 4G/5G/3G/E RAT label while keeping signal bars. */
    val mobileDataEnabled: Boolean = true
)

data class BatteryDisplayState(
    val level: Int,
    val pluggedIn: Boolean,
    val charging: Boolean,
    val charged: Boolean,
    val powerSave: Boolean
)

enum class BatteryTone {
    CHARGING_GREEN,
    POWER_SAVE_YELLOW,
    LOW_RED,
    NORMAL
}

enum class LeadingAccessory {
    NONE,
    VIBRATE,
    SILENT,
    FOCUS
}

object IosStatusRules {
    private const val NETWORK_TYPE_GPRS = 1
    private const val NETWORK_TYPE_EDGE = 2
    private const val NETWORK_TYPE_UMTS = 3
    private const val NETWORK_TYPE_HSDPA = 8
    private const val NETWORK_TYPE_HSUPA = 9
    private const val NETWORK_TYPE_HSPA = 10
    private const val NETWORK_TYPE_LTE = 13
    private const val NETWORK_TYPE_HSPAP = 15
    private const val NETWORK_TYPE_LTE_CA = 19
    private const val NETWORK_TYPE_NR = 20

    private const val OVERRIDE_NETWORK_TYPE_LTE_CA = 1
    private const val OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO = 2
    private const val OVERRIDE_NETWORK_TYPE_NR_NSA = 3
    private const val OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE = 4
    private const val OVERRIDE_NETWORK_TYPE_NR_ADVANCED = 5

    /** 双卡堆叠时，当前数据卡在上，另一张卡在下。 */
    fun orderSimsForIos(sims: List<SimSignalState>): List<SimSignalState> {
        if (sims.size <= 1) return sims
        return sims.sortedWith(
            compareByDescending<SimSignalState> { it.isDataSim }
                .thenBy { it.slotIndex }
                .thenBy { it.subId }
        )
    }

    /** 将 Wi-Fi 信号强度（dBm）映射为 1 到 3 段图形。 */
    fun mapWifiRssiToIosBars(rssi: Int): Int = when {
        rssi >= -70 -> 3
        rssi >= -82 -> 2
        else -> 1
    }

    /** WifiInfo.INVALID_RSSI（-127）等占位值不代表真实信号。 */
    fun isValidWifiRssi(rssi: Int): Boolean = rssi > INVALID_WIFI_RSSI && rssi <= 0

    /**
     * 排除继承 Wi-Fi 传输类型但缺少 NOT_VPN 的虚拟网络、无互联网能力的本地或点对点连接，以及受限或不受信任的网络。
     */
    fun isEligibleWifiNetwork(
        hasWifiTransport: Boolean,
        hasVpnTransport: Boolean,
        hasNotVpnCapability: Boolean,
        hasInternetCapability: Boolean,
        hasTrustedCapability: Boolean,
        hasNotRestrictedCapability: Boolean
    ): Boolean = hasWifiTransport &&
        !hasVpnTransport &&
        hasNotVpnCapability &&
        hasInternetCapability &&
        hasTrustedCapability &&
        hasNotRestrictedCapability

    /**
     * 当默认路由只走蜂窝网络时，后台残留的未验证 Wi-Fi 不能遮住制式标签。
     * 这里也包括使用蜂窝网络的 VPN。
     */
    fun isCellularOnlyDefaultNetwork(
        hasCellularTransport: Boolean,
        hasWifiTransport: Boolean
    ): Boolean = hasCellularTransport && !hasWifiTransport

    /** 结合符合条件的 Wi-Fi 信号和默认路由，计算连接状态与等级。 */
    fun resolveEffectiveWifiState(
        wifiRssis: Collection<Int>,
        defaultNetworkIsCellularOnly: Boolean
    ): Pair<Boolean, Int> {
        if (defaultNetworkIsCellularOnly) return false to 0
        val maxRssi = wifiRssis.maxOrNull() ?: return false to 0
        return true to mapWifiRssiToIosBars(maxRssi)
    }

    /**
     * 飞行模式或已连接 Wi-Fi 时隐藏蜂窝制式标签，其余情况显示 5GA、5G、4G 等。
     */
    fun resolveVisibleRatLabel(state: NetworkDisplayState): String? {
        if (state.airplaneMode) return null
        if (state.wifiConnected) return null
        if (!state.mobileDataEnabled) return null
        val ordered = orderSimsForIos(state.sims)
        val primary = ordered.firstOrNull { it.isDataSim && it.inService }
            ?: ordered.firstOrNull { it.inService }
            ?: return null
        return primary.ratLabel.takeIf { it.isNotEmpty() }
    }

    /**
     * 结合 IMS 注册属性和系统 VoWiFi 状态，区分 Wi-Fi 通话与跨卡备用通话。
     */
    fun resolveWifiCallingMode(
        imsTransportType: Int?,
        imsAttributeFlags: Int,
        imsRegistrationTech: Int?,
        vivoVowifi: Boolean
    ): WifiCallingMode {
        if (imsRegistrationTech == IMS_REG_TECH_CROSS_SIM ||
            (imsAttributeFlags and IMS_ATTR_EPDG_OVER_CELL_INTERNET) != 0
        ) {
            return WifiCallingMode.CELLULAR_DATA
        }
        if (imsRegistrationTech == IMS_REG_TECH_IWLAN ||
            imsTransportType == IMS_TRANSPORT_WLAN
        ) {
            return WifiCallingMode.WIFI
        }
        if (imsRegistrationTech == IMS_REG_TECH_LTE ||
            imsRegistrationTech == IMS_REG_TECH_NR ||
            imsTransportType == IMS_TRANSPORT_WWAN
        ) {
            return WifiCallingMode.NONE
        }
        return if (vivoVowifi) WifiCallingMode.WIFI else WifiCallingMode.NONE
    }

    /** 判断标签是否为“SIM 1”“卡 2”等卡槽占位符，有真实运营商名称时优先显示名称。 */
    fun isGenericSimPlaceholder(raw: String?): Boolean {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return true
        return GENERIC_SIM_PLACEHOLDER_REGEX.matches(t)
    }

    /** 去掉运营商已附加的 Wi-Fi 通话或备用通话后缀，同时保证名称非空。 */
    fun stripWifiCallingSuffix(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return ""
        val stripped = WFC_SUFFIX_REGEX.replace(t, "").trim()
        return stripped.ifEmpty { t }
    }

    /**
     * 去掉 simCarrierIdName 末尾的国家代码，例如将 T-Mobile - US 归一为 T-Mobile。
     */
    fun stripCarrierCountrySuffix(raw: String?): String {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return ""
        val stripped = CARRIER_COUNTRY_SUFFIX_REGEX.replace(t, "").trim()
        return stripped.ifEmpty { t }
    }

    /**
     * 优先使用当前网络与运营商名称。
     * 无服务时仍应能从 SIM 卡信息中取得归属运营商，以供 Wi-Fi 通话显示。
     */
    fun resolveCarrierName(
        carrierName: String?,
        networkOperatorName: String?,
        simOperatorName: String?,
        simCarrierIdName: String?,
        displayName: String?
    ): String {
        val primaryCandidates = listOf(
            stripWifiCallingSuffix(carrierName),
            stripWifiCallingSuffix(networkOperatorName),
            stripWifiCallingSuffix(simOperatorName),
            stripWifiCallingSuffix(stripCarrierCountrySuffix(simCarrierIdName)),
            stripWifiCallingSuffix(displayName)
        )
        val realCarrier = primaryCandidates.firstOrNull {
            !isEmergencyOrNoServiceLabel(it) && !isGenericSimPlaceholder(it)
        }
        if (realCarrier != null) return realCarrier
        return stripWifiCallingSuffix(displayName).takeUnless { isEmergencyOrNoServiceLabel(it) }.orEmpty()
    }

    /** Wi-Fi 和跨卡备用通话需要使用归属运营商名称，避免漫游时误显示当前接入的运营商。 */
    fun resolveHomeCarrierName(
        simOperatorName: String?,
        simCarrierIdName: String?,
        wfcSpnName: String?,
        displayName: String?
    ): String {
        val candidates = listOf(
            stripWifiCallingSuffix(simOperatorName),
            stripWifiCallingSuffix(stripCarrierCountrySuffix(simCarrierIdName)),
            stripWifiCallingSuffix(wfcSpnName),
            stripWifiCallingSuffix(displayName)
        )
        return candidates.firstOrNull {
            !isEmergencyOrNoServiceLabel(it) && !isGenericSimPlaceholder(it)
        }.orEmpty()
    }

    /** 将系统的无服务、仅限紧急呼叫等提示统一识别为“无服务”。 */
    fun isEmergencyOrNoServiceLabel(raw: String?): Boolean {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty()) return true
        return t.contains("紧急") ||
            t.contains("无服务") ||
            t.contains("无信号") ||
            t.contains("emergency", ignoreCase = true) ||
            t.contains("no service", ignoreCase = true)
    }

    /**
     * Format carrier text for Control Center and lock screen.
     * Shows "<carrier> Wi-Fi" for Wi-Fi calling, "<carrier> using Cellular Data" for cross-SIM backup calling,
     * and "No Service" when out of service.
     */
    fun formatControlCenterCarrier(sim: SimSignalState): String {
        val networkBase = stripWifiCallingSuffix(sim.carrierName)
            .takeUnless { isEmergencyOrNoServiceLabel(it) }
        val wfcBase = stripWifiCallingSuffix(sim.homeCarrierName)
            .takeUnless { isEmergencyOrNoServiceLabel(it) || isGenericSimPlaceholder(it) }
            ?: networkBase
        return when (sim.wifiCallingMode) {
            WifiCallingMode.WIFI -> if (wfcBase != null) "$wfcBase Wi-Fi" else "Wi-Fi"
            WifiCallingMode.CELLULAR_DATA -> if (wfcBase != null) "$wfcBase using Cellular Data" else "using Cellular Data"
            WifiCallingMode.NONE -> {
                if (!sim.inService || networkBase == null) "No Service" else networkBase
            }
        }
    }

    /**
     * Returns an override label for the lock screen only when [sim] is registered over Wi-Fi or cross-SIM calling.
     */
    fun resolveKeyguardWifiCallingText(sim: SimSignalState?): String? {
        if (sim == null || sim.wifiCallingMode == WifiCallingMode.NONE) return null
        return formatControlCenterCarrier(sim)
    }

    /**
     * Select a SIM with Wi-Fi Calling enabled, preferring unregistered lines first, then active ones.
     */
    fun selectWifiCallingTargetSim(
        sims: List<SimSignalState>,
        wfcEnabledSubIds: Set<Int>
    ): SimSignalState? {
        val ordered = orderSimsForIos(sims)
        return ordered.firstOrNull { it.subId in wfcEnabledSubIds && it.wifiCallingMode == WifiCallingMode.NONE }
            ?: ordered.firstOrNull { it.wifiCallingMode != WifiCallingMode.NONE }
            ?: ordered.firstOrNull { it.subId in wfcEnabledSubIds }
    }

    /**
     * Build the Quick Settings tile label and subtitle.
     * Single-cell OriginOS 7 tiles display only the main label, so progress/error states use short titles.
     */
    fun resolveWifiCallingTileUi(state: WifiCallingTileState): WfcTilePresentation {
        val defaultTitle = "Wi-Fi Calling"
        if (state.kicking) {
            val label = if (state.kickStage >= 2) "Re-registering…" else "Enabling…"
            return WfcTilePresentation(WfcTileVisualState.KICKING, label, label)
        }
        val switchState = if (state.forced) WfcTileVisualState.ACTIVE else WfcTileVisualState.INACTIVE
        if (state.active && !state.hasUnregisteredWfcSim) {
            val sub = state.carrierLabel.trim().ifEmpty { "Connected" }
            return WfcTilePresentation(switchState, defaultTitle, sub)
        }
        if (state.targetSubId < 0) {
            val sub = if (state.synced) "Disabled" else "Tap to enable"
            val visual = if (state.synced) WfcTileVisualState.UNAVAILABLE else WfcTileVisualState.INACTIVE
            return WfcTilePresentation(visual, defaultTitle, sub)
        }
        val carrier = stripWifiCallingSuffix(state.carrierLabel).takeUnless { isEmergencyOrNoServiceLabel(it) }.orEmpty()
        if (state.lastResult.isNotBlank()) {
            val res = state.lastResult.trim()
            val shortLabel = when {
                res.contains("call", ignoreCase = true) || res.contains("通话") -> "In-call skip"
                res.contains("fail", ignoreCase = true) || res.contains("error", ignoreCase = true) || res.contains("异常") -> "Error"
                else -> "Not registered"
            }
            return WfcTilePresentation(switchState, shortLabel, res)
        }
        if (!state.wifiConnected) {
            val sub = if (carrier.isNotEmpty()) "$carrier · No Wi-Fi" else "Waiting for Wi-Fi"
            return WfcTilePresentation(switchState, "No Wi-Fi", sub)
        }
        val sub = if (carrier.isNotEmpty()) "$carrier · Not registered" else "Tap to enable"
        return WfcTilePresentation(switchState, defaultTitle, sub)
    }

    /** Data SIM is placed on row 1. In airplane mode, SIMs with active Wi-Fi calling stay visible beside the airplane glyph. */
    fun resolveControlCenterRows(state: NetworkDisplayState): List<ControlCenterRow> {
        val ordered = orderSimsForIos(state.sims).take(2)
        val dual = ordered.size >= 2
        if (state.airplaneMode) {
            val activeWfc = ordered.mapIndexedNotNull { index, sim ->
                if (sim.wifiCallingMode != WifiCallingMode.NONE) index to sim else null
            }
            if (activeWfc.isEmpty()) {
                return listOf(ControlCenterRow(ControlCenterLeadingIcon.AIRPLANE, null, null, "Airplane Mode"))
            }
            return activeWfc.mapIndexed { rowIdx, (simIdx, sim) ->
                ControlCenterRow(
                    leadingIcon = if (rowIdx == 0) ControlCenterLeadingIcon.AIRPLANE else ControlCenterLeadingIcon.NONE,
                    sim = null,
                    badge = if (dual) SIM_BADGES[simIdx] else null,
                    text = formatControlCenterCarrier(sim)
                )
            }
        }
        if (ordered.isEmpty()) {
            return listOf(ControlCenterRow(ControlCenterLeadingIcon.NONE, null, null, "No SIM"))
        }
        return ordered.mapIndexed { i, sim ->
            ControlCenterRow(
                leadingIcon = ControlCenterLeadingIcon.SIGNAL_BARS,
                sim = sim,
                badge = if (dual) SIM_BADGES[i] else null,
                text = formatControlCenterCarrier(sim)
            )
        }
    }

    fun isSimEffectivelyInService(sim: SimSignalState): Boolean =
        sim.inService && !isEmergencyOrNoServiceLabel(sim.carrierName)

    /** Focus moon indicator only; silent and vibrate use the stock OriginOS StatusBarIconView drawables. */
    fun resolveLeadingAccessory(state: NetworkDisplayState): LeadingAccessory = when {
        state.focusOn -> LeadingAccessory.FOCUS
        else -> LeadingAccessory.NONE
    }

    /** Determine VoLTE / VoNR state from IMS registration attributes, 5G SA VoPS, and cellular RAT. */
    fun resolveVoiceService(
        imsTransportType: Int?,
        imsRegistrationTech: Int?,
        networkType: Int,
        wifiCallingMode: WifiCallingMode,
        voiceNetworkType: Int = 0,
        nrVopsSupported: Boolean = false
    ): VoiceServiceType {
        if (wifiCallingMode != WifiCallingMode.NONE) return VoiceServiceType.NONE
        if (imsRegistrationTech == IMS_REG_TECH_NR) return VoiceServiceType.VONR
        if (networkType == NETWORK_TYPE_NR && (voiceNetworkType == NETWORK_TYPE_NR || nrVopsSupported)) {
            return VoiceServiceType.VONR
        }
        if (imsRegistrationTech == IMS_REG_TECH_LTE) return VoiceServiceType.VOLTE
        if (imsTransportType == IMS_TRANSPORT_WWAN) {
            return when (networkType) {
                NETWORK_TYPE_NR -> VoiceServiceType.VONR
                NETWORK_TYPE_LTE, NETWORK_TYPE_LTE_CA -> VoiceServiceType.VOLTE
                else -> VoiceServiceType.NONE
            }
        }
        return VoiceServiceType.NONE
    }

    /** Pick the status bar VoWiFi / VoNR / VoLTE badge to display (VoWiFi when Wi-Fi is connected, otherwise data SIM VoNR > VoLTE). */
    fun resolveVisibleVoiceService(state: NetworkDisplayState): VoiceServiceType {
        if (state.wifiConnected) return VoiceServiceType.VOWIFI
        if (state.airplaneMode) return VoiceServiceType.NONE
        val ordered = orderSimsForIos(state.sims).filter { it.inService && it.voiceService != VoiceServiceType.NONE }
        val dataSimVoice = ordered.firstOrNull { it.isDataSim }?.voiceService
        if (dataSimVoice != null) return dataSimVoice
        if (ordered.any { it.voiceService == VoiceServiceType.VONR }) return VoiceServiceType.VONR
        if (ordered.any { it.voiceService == VoiceServiceType.VOLTE }) return VoiceServiceType.VOLTE
        return VoiceServiceType.NONE
    }

    /**
     * Choose battery capsule fill color.
     * Charging uses iOS green fill with the lightning bolt.
     */
    fun resolveBatteryVisualTone(state: BatteryDisplayState): BatteryTone = when {
        state.pluggedIn -> BatteryTone.CHARGING_GREEN
        state.powerSave -> BatteryTone.POWER_SAVE_YELLOW
        state.level <= 20 -> BatteryTone.LOW_RED
        else -> BatteryTone.NORMAL
    }

    /**
     * Format cellular RAT with carrier aggregation / NR advanced suffixes:
     * 5G++, 5G+, 5G, 4G++, 4G+, 4G, 3G, E.
     */
    fun formatTelephonyRat(
        networkType: Int,
        overrideNetworkType: Int,
        carrierAggregation: Boolean = false,
        bandwidthCount: Int = 0
    ): String = when (overrideNetworkType) {
        OVERRIDE_NETWORK_TYPE_NR_ADVANCED -> {
            if (bandwidthCount >= 3 || (carrierAggregation && bandwidthCount >= 2)) "5G++" else "5G+"
        }
        OVERRIDE_NETWORK_TYPE_NR_NSA_MMWAVE -> "5G+"
        OVERRIDE_NETWORK_TYPE_NR_NSA -> {
            if (carrierAggregation || bandwidthCount >= 2) "5G+" else "5G"
        }
        OVERRIDE_NETWORK_TYPE_LTE_ADVANCED_PRO -> "4G++"
        OVERRIDE_NETWORK_TYPE_LTE_CA -> {
            if (bandwidthCount >= 3) "4G++" else "4G+"
        }
        else -> when (networkType) {
            NETWORK_TYPE_NR -> when {
                bandwidthCount >= 3 -> "5G++"
                carrierAggregation || bandwidthCount >= 2 -> "5G+"
                else -> "5G"
            }
            NETWORK_TYPE_LTE, NETWORK_TYPE_LTE_CA -> when {
                bandwidthCount >= 3 -> "4G++"
                carrierAggregation || bandwidthCount >= 2 -> "4G+"
                else -> "4G"
            }
            NETWORK_TYPE_UMTS, NETWORK_TYPE_HSDPA, NETWORK_TYPE_HSUPA,
            NETWORK_TYPE_HSPA, NETWORK_TYPE_HSPAP -> "3G"
            NETWORK_TYPE_EDGE, NETWORK_TYPE_GPRS -> "E"
            else -> ""
        }
    }

    /** Split RAT label into main text and compact suffix (+, ++, or A). */
    fun splitRatLabel(label: String): Pair<String, String> = when {
        label.endsWith("++") -> label.dropLast(2) to "++"
        label.endsWith("+") -> label.dropLast(1) to "+"
        label == "5GA" -> "5G" to "A"
        else -> label to ""
    }

    /** Format combined network speed (bytes/sec) into compact two-line (value, unit) strings. */
    fun formatNetworkSpeed(bytesPerSec: Long): Pair<String, String> {
        val bps = bytesPerSec.coerceAtLeast(0L)
        if (bps == 0L) {
            return "0" to "KB/s"
        }
        val kbps = bps / 1024.0
        if (kbps < 100.0) {
            val formatted = String.format(java.util.Locale.US, "%.1f", kbps)
            return (if (formatted == "0.0") "0" else formatted) to "KB/s"
        }
        if (kbps < 1024.0) {
            return kotlin.math.round(kbps).toInt().toString() to "KB/s"
        }
        val mbps = kbps / 1024.0
        if (mbps < 100.0) {
            return String.format(java.util.Locale.US, "%.1f", mbps) to "MB/s"
        }
        if (mbps < 1024.0) {
            return kotlin.math.round(mbps).toInt().toString() to "MB/s"
        }
        val gbps = mbps / 1024.0
        return String.format(java.util.Locale.US, "%.1f", gbps) to "GB/s"
    }

    /**
     * 去掉单数字小时的前导零，例如 03:25 显示为 3:25，保留 00 点和两位数小时。
     */
    fun formatIosClockText(raw: CharSequence): CharSequence {
        if (raw.length >= 4 && raw[0] == '0' && raw[1] in '1'..'9' && raw[2] == ':') {
            return raw.subSequence(1, raw.length)
        }
        return raw
    }

    /**
     * 在 [maxAllowedWidthPx] 内先尝试正常间距，再尝试紧凑间距。
     * 仅能容纳一个图标时，连接 Wi-Fi 则保留 Wi-Fi，否则保留信号柱。
     */
    fun resolveClusterLayout(
        signalWidthPx: Float,
        slot2WidthPx: Float,
        isWifiSlot2: Boolean,
        normalGapPx: Float,
        tightGapPx: Float,
        maxAllowedWidthPx: Int
    ): ClusterSlotVisibility {
        if (maxAllowedWidthPx <= 0) return ClusterSlotVisibility(false, false, 0f)
        val limit = maxAllowedWidthPx + 1f
        if (signalWidthPx > 0f && slot2WidthPx > 0f) {
            if (signalWidthPx + normalGapPx + slot2WidthPx <= limit) {
                return ClusterSlotVisibility(true, true, normalGapPx)
            }
            if (signalWidthPx + tightGapPx + slot2WidthPx <= limit) {
                return ClusterSlotVisibility(true, true, tightGapPx)
            }
            return if (isWifiSlot2) {
                when {
                    slot2WidthPx <= limit -> ClusterSlotVisibility(false, true, 0f)
                    signalWidthPx <= limit -> ClusterSlotVisibility(true, false, 0f)
                    else -> ClusterSlotVisibility(false, false, 0f)
                }
            } else {
                if (signalWidthPx <= limit) {
                    ClusterSlotVisibility(true, false, 0f)
                } else {
                    ClusterSlotVisibility(false, false, 0f)
                }
            }
        }
        if (slot2WidthPx > 0f) {
            return ClusterSlotVisibility(false, slot2WidthPx <= limit, 0f)
        }
        if (signalWidthPx > 0f) {
            return ClusterSlotVisibility(signalWidthPx <= limit, false, 0f)
        }
        return ClusterSlotVisibility(false, false, 0f)
    }

    /**
     * 左右两侧可用区间依次为 [17 pt, 左边界 − 8 pt] 和 [右边界 + 8 pt, 屏宽 − 18 pt]。
     * 按短边除以 402 换算点数。
     * 竖屏合并挖孔、125 pt 虚拟岛和展开的原子岛边界，横屏只避开真实挖孔与活动原子岛。
     */
    fun iosEarsPx(
        screenWidthPx: Int,
        cutoutLeftPx: Float,
        cutoutRightPx: Float,
        islandWidthPx: Float = 0f,
        islandTranslationXPx: Float = 0f,
        useVirtualIsland: Boolean = true,
        baseWidthPx: Int = screenWidthPx
    ): FloatArray {
        val w = screenWidthPx.toFloat()
        val pt = baseWidthPx.toFloat() / IOS_CANVAS_WIDTH_PT
        var edgeLeft = cutoutLeftPx
        var edgeRight = cutoutRightPx
        if (useVirtualIsland) {
            val virtualHalf = IOS_VIRTUAL_ISLAND_PT * pt * 0.5f
            edgeLeft = minOf(edgeLeft, w * 0.5f - virtualHalf)
            edgeRight = maxOf(edgeRight, w * 0.5f + virtualHalf)
        }
        if (islandWidthPx > 0f) {
            edgeLeft = minOf(edgeLeft, w * 0.5f - islandWidthPx * 0.5f + islandTranslationXPx)
            edgeRight = maxOf(edgeRight, w * 0.5f + islandWidthPx * 0.5f + islandTranslationXPx)
        }
        return floatArrayOf(
            IOS_LEADING_INSET_PT * pt,
            edgeLeft - IOS_ISLAND_GAP_PT * pt,
            edgeRight + IOS_ISLAND_GAP_PT * pt,
            w - IOS_TRAILING_INSET_PT * pt
        )
    }

    /**
     * Computes trailing network cluster and battery placement using layout bounds and stock right padding.
     * In the idle state, preserves [stockPaddingEndPx] instead of centering inside the right ear.
     * When an active island narrows the space, shifts right only as needed up to [earEndPx].
     */
    fun resolveTrailingGroupPlacement(
        earStartPx: Float,
        earEndPx: Float,
        barRightPx: Float,
        batteryWidthPx: Float,
        drawnClusterWidthPx: Float,
        fullClusterWidthPx: Float = drawnClusterWidthPx,
        maxExtraRightShiftPx: Float = 0f,
        stockPaddingEndPx: Int = 0
    ): TrailingGroupPlacement {
        val drawnGroupW = drawnClusterWidthPx.coerceAtLeast(0f) + batteryWidthPx.coerceAtLeast(0f)
        val stockRight = barRightPx - stockPaddingEndPx.coerceAtLeast(0)
        val maxRight = maxOf(stockRight, earEndPx)
        val minClearRight = minOf(earStartPx + drawnGroupW, maxRight)
        val targetRight = maxOf(stockRight, minClearRight)
        val paddingEnd = kotlin.math.round(barRightPx - targetRight).toInt().coerceAtLeast(0)
        val extraShift = (targetRight - barRightPx).coerceIn(0f, maxExtraRightShiftPx.coerceAtLeast(0f))
        return TrailingGroupPlacement(paddingEndPx = paddingEnd, extraBatteryShiftPx = extraShift)
    }

    private const val IOS_CANVAS_WIDTH_PT = 402f
    private const val IOS_LEADING_INSET_PT = 17f
    private const val IOS_TRAILING_INSET_PT = 18f
    private const val IOS_ISLAND_GAP_PT = 8f
    private const val IOS_VIRTUAL_ISLAND_PT = 125f
    private val SIM_BADGES = arrayOf("P", "S")
    private val GENERIC_SIM_PLACEHOLDER_REGEX = Regex("^(?:SIM|CARD|卡)\\s*[1-3]$", RegexOption.IGNORE_CASE)
    private val WFC_SUFFIX_REGEX = Regex(
        "\\s+(?:Wi-?Fi\\s*Calling|Wi-?Fi\\s*Call|Wi-?Fi|WLAN\\s*Calling|WLAN\\s*Call|WLAN\\s*通话|WLAN|using\\s+Cellular\\s+Data|使用蜂窝数据)$",
        RegexOption.IGNORE_CASE
    )
    private val CARRIER_COUNTRY_SUFFIX_REGEX = Regex("\\s*-\\s*[A-Z]{2}$")

    const val INVALID_WIFI_RSSI = -127
    const val IMS_REG_TECH_NONE = -1
    const val IMS_REG_TECH_LTE = 0
    const val IMS_REG_TECH_IWLAN = 1
    const val IMS_REG_TECH_CROSS_SIM = 2
    const val IMS_REG_TECH_NR = 3
    const val IMS_TRANSPORT_WWAN = 1
    const val IMS_TRANSPORT_WLAN = 2
    const val IMS_ATTR_EPDG_OVER_CELL_INTERNET = 1
}
