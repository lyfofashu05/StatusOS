package io.github.lyfofashu05.statusos.xposed

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.RemoteException
import android.os.SystemClock
import android.provider.Settings
import android.telephony.CarrierConfigManager
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.telephony.ims.ImsManager
import android.telephony.ims.ImsMmTelManager
import android.telephony.ims.ImsReasonInfo
import android.telephony.ims.ImsRegistrationAttributes
import android.telephony.ims.ImsStateCallback
import android.telephony.ims.RegistrationManager
import android.view.View
import androidx.annotation.RequiresApi
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.config.HookConfig
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.model.BatteryDisplayState
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import io.github.lyfofashu05.statusos.model.SimSignalState
import io.github.lyfofashu05.statusos.model.VoiceServiceType
import io.github.lyfofashu05.statusos.model.WifiCallingMode
import io.github.lyfofashu05.statusos.xposed.ui.NetworkStateView
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** Monitors SystemUI cellular, Wi-Fi, IMS/VoLTE/VoNR, ringer, network speed, and airplane mode state. */
object IosStatusStateMonitor {

    data class PreviewOverride(
        val active: Boolean = false,
        val dualSim: Boolean? = null,
        val sim1Level: Int? = null,
        val sim2Level: Int? = null,
        val sim1InService: Boolean? = null,
        val sim2InService: Boolean? = null,
        val sim1Carrier: String? = null,
        val sim2Carrier: String? = null,
        val sim1Wfc: WifiCallingMode? = null,
        val sim2Wfc: WifiCallingMode? = null,
        val wifiConnected: Boolean? = null,
        val wifiLevel: Int? = null,
        val rat: String? = null,
        val airplane: Boolean? = null,
        val batLevel: Int? = null,
        val batCharging: Boolean? = null,
        val batPowerSave: Boolean? = null,
        val focus: Boolean? = null,
        val silent: Boolean? = null,
        val vibrate: Boolean? = null,
        val speedBps: Long? = null,
        val voiceService: VoiceServiceType? = null
    )

    private data class ImsRegSnapshot(
        val transportType: Int? = null,
        val attributeFlags: Int = 0,
        val regTech: Int? = null
    )

    @Volatile
    private var started = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var hookConfig: HookConfig? = null

    @Volatile
    private var sysUiClassLoader: ClassLoader? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val networkViews = mutableListOf<WeakReference<NetworkStateView>>()
    private val batteryViews = WeakHashMap<View, Boolean>()

    private val simMap = ConcurrentHashMap<Int, SimSignalState>()
    private val activeCallbacks = ConcurrentHashMap<Int, TelephonyCallback>()
    private val activeImsStateCallbacks = ConcurrentHashMap<Int, Any>()
    private val activeImsRegCallbacks = ConcurrentHashMap<Int, Any>()
    private val imsRegMap = ConcurrentHashMap<Int, ImsRegSnapshot>()
    private val simOverrideTypeMap = ConcurrentHashMap<Int, Int>()
    private val vivoVowifiBySlot = ConcurrentHashMap<Int, Boolean>()
    private val wfcEnabledSubIds = ConcurrentHashMap.newKeySet<Int>()
    private val wifiNetworks = ConcurrentHashMap<Network, Int>()
    private val vpnNetworks = ConcurrentHashMap.newKeySet<Network>()

    @Volatile
    private var wifiFallbackRssi: Int? = null

    @Volatile
    private var lastBroadcastTileKey: String = ""

    @Volatile
    private var wfcReplyMessenger: Messenger? = null

    @Volatile
    private var wfcTileListening: Boolean = false

    @Volatile
    private var freezeApiResolved: Boolean = false

    @Volatile
    private var isFrozenPackageMethod: Method? = null

    @Volatile
    private var forceUnfreezePackageMethod: Method? = null

    private val clearWfcResultRunnable = Runnable {
        if (!WifiCallingKickController.isKicking() && WifiCallingKickController.lastResult.isNotBlank()) {
            WifiCallingKickController.clearLastResult()
            if (wfcTileListening) {
                appContext?.let { ctx -> broadcastWfcTileState(ctx, currentState, force = true) }
            } else {
                lastBroadcastTileKey = ""
            }
        }
    }

    @Volatile
    private var vpnActive = false

    @Volatile
    private var rotationLocked = false

    @Volatile
    private var focusOn = false

    @Volatile
    private var silentOn = false

    @Volatile
    private var vibrateOn = false

    @Volatile
    private var mobileDataEnabled = true

    @Volatile
    private var screenInteractive = true

    @Volatile
    private var lastTrafficBytes: Long = -1L

    @Volatile
    private var lastTrafficTimeMs: Long = 0L

    @Volatile
    private var networkSpeedBytesPerSec: Long = -1L

    @Volatile
    private var speedPolling = false

    private val speedPollRunnable = object : Runnable {
        override fun run() {
            val enabled = hookConfig?.let { it.isEnabled() && it.isShowNetworkSpeed() } == true
            if (!enabled || !screenInteractive) {
                stopSpeedPolling(clearValue = !enabled)
                return
            }
            sampleNetworkSpeed()
            mainHandler.postDelayed(this, NETWORK_SPEED_INTERVAL_MS)
        }
    }

    /** Called on the main thread when Focus, Silent, or Vibrate state changes. */
    var onIndicatorsChanged: (() -> Unit)? = null

    /** Called on the main thread when [NetworkDisplayState] updates. */
    var onNetworkStateChanged: ((NetworkDisplayState) -> Unit)? = null

    @Volatile
    private var vivoImsStateAction: String = DEFAULT_VIVO_IMS_STATE_ACTION

    @Volatile
    private var airplaneMode = false

    @Volatile
    private var activeDefaultNetwork: Network? = null

    @Volatile
    private var defaultNetworkIsCellularOnly = false

    @Volatile
    private var defaultDataSubId = SubscriptionManager.INVALID_SUBSCRIPTION_ID

    @Volatile
    private var previewOverride = PreviewOverride()

    @Volatile
    private var currentState = NetworkDisplayState()

    var onConfigReloaded: (() -> Unit)? = null

    @SuppressLint("MissingPermission")
    fun ensureStarted(context: Context, config: HookConfig, classLoader: ClassLoader? = null) {
        if (classLoader != null && sysUiClassLoader == null) {
            sysUiClassLoader = classLoader
        }
        if (started) return
        synchronized(this) {
            if (started) return
            started = true
            val app = context.applicationContext ?: context
            appContext = app
            hookConfig = config
            if (classLoader != null) {
                sysUiClassLoader = classLoader
            }
            vivoImsStateAction = resolveVivoImsStateAction(app)

            readAirplaneMode(app)
            screenInteractive = runCatching {
                app.getSystemService(PowerManager::class.java)?.isInteractive ?: true
            }.getOrDefault(true)
            registerConnectivity(app)
            registerTelephony(app)
            registerReceiversAndObservers(app)
            syncSpeedPolling()
            recomputeAndDispatch()
        }
    }

    fun registerNetworkView(view: NetworkStateView) {
        synchronized(networkViews) {
            networkViews.removeAll { it.get() == null || it.get() === view }
            networkViews.add(WeakReference(view))
        }
        view.updateState(currentState)
    }

    fun isRotationLocked(): Boolean = rotationLocked

    fun registerBatteryView(view: View) {
        synchronized(batteryViews) {
            if (batteryViews.containsKey(view)) return
            batteryViews[view] = true
        }
    }

    fun resolveBatteryState(real: BatteryDisplayState): BatteryDisplayState {
        val ov = previewOverride
        if (!ov.active) return real
        return BatteryDisplayState(
            level = ov.batLevel ?: real.level,
            pluggedIn = ov.batCharging ?: real.pluggedIn,
            charging = ov.batCharging ?: real.charging,
            charged = real.charged,
            powerSave = ov.batPowerSave ?: real.powerSave
        )
    }

    fun getCurrentNetworkState(): NetworkDisplayState = currentState

    private fun readAirplaneMode(context: Context) {
        airplaneMode = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        }.getOrDefault(false)
    }

    private fun isEligibleWifiCapabilities(caps: NetworkCapabilities): Boolean =
        IosStatusRules.isEligibleWifiNetwork(
            hasWifiTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
            hasVpnTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
            hasNotVpnCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
            hasInternetCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
            hasTrustedCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_TRUSTED),
            hasNotRestrictedCapability = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED)
        )

    @SuppressLint("MissingPermission")
    private fun resolveWifiRssi(context: Context, caps: NetworkCapabilities): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val strength = caps.signalStrength
            if (strength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED &&
                IosStatusRules.isValidWifiRssi(strength)
            ) {
                return strength
            }
            val transportRssi = (caps.transportInfo as? WifiInfo)?.rssi
            if (transportRssi != null && IosStatusRules.isValidWifiRssi(transportRssi)) {
                return transportRssi
            }
        }
        val mgrRssi = runCatching {
            @Suppress("DEPRECATION")
            context.getSystemService(WifiManager::class.java)?.connectionInfo?.rssi
        }.getOrNull()
        return if (mgrRssi != null && IosStatusRules.isValidWifiRssi(mgrRssi)) {
            mgrRssi
        } else {
            DEFAULT_VALID_WIFI_RSSI
        }
    }

    @Volatile
    private var wifiSsid: String = ""

    private fun cleanWifiSsid(raw: String?): String {
        val t = raw?.trim().orEmpty().removeSurrounding("\"").trim()
        if (t.isEmpty() || t.equals("<unknown ssid>", ignoreCase = true) || t == "0x") return ""
        return t
    }

    @SuppressLint("MissingPermission")
    private fun resolveWifiSsid(context: Context, caps: NetworkCapabilities): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fromCaps = cleanWifiSsid((caps.transportInfo as? WifiInfo)?.ssid)
            if (fromCaps.isNotEmpty()) return fromCaps
        }
        val fromMgr = runCatching {
            @Suppress("DEPRECATION")
            cleanWifiSsid(context.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid)
        }.getOrDefault("")
        return fromMgr
    }

    @SuppressLint("MissingPermission")
    private fun refreshActiveWifi(context: Context, dispatch: Boolean = false) {
        val wifiMgr = context.getSystemService(WifiManager::class.java)
        val wifiEnabled = runCatching { wifiMgr?.isWifiEnabled ?: false }.getOrDefault(false)
        val cm = context.getSystemService(ConnectivityManager::class.java)
        var foundRssi: Int? = null
        var foundSsid = ""
        var activeIsWifi = false
        if (cm != null) {
            val active = cm.activeNetwork
            val activeCaps = if (active != null) cm.getNetworkCapabilities(active) else null
            if (activeCaps != null) {
                if (wifiEnabled && activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    activeIsWifi = true
                    foundRssi = resolveWifiRssi(context, activeCaps)
                    foundSsid = resolveWifiSsid(context, activeCaps)
                }
                defaultNetworkIsCellularOnly = IosStatusRules.isCellularOnlyDefaultNetwork(
                    hasCellularTransport = activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                    hasWifiTransport = activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                )
            } else {
                defaultNetworkIsCellularOnly = false
            }
        }
        if (!wifiEnabled) {
            wifiNetworks.clear()
            foundRssi = null
            foundSsid = ""
        }
        val changed = wifiFallbackRssi != foundRssi || wifiSsid != foundSsid
        wifiFallbackRssi = foundRssi
        wifiSsid = foundSsid
        if (activeIsWifi) {
            defaultNetworkIsCellularOnly = false
        }
        if (dispatch && changed) {
            recomputeAndDispatch()
        }
    }

    @SuppressLint("MissingPermission")
    private fun hasActiveInternet(): Boolean {
        if (airplaneMode) return false
        val ctx = appContext ?: return false
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            )
    }

    @SuppressLint("MissingPermission")
    private fun registerConnectivity(context: Context) {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            refreshActiveWifi(context, dispatch = false)
            // Relaxed request matches all non-VPN Wi-Fi networks (including captive portals,
            // local routers, and Vivo dual-channel acceleration) so the Wi-Fi glyph never drops out.
            val wifiRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm.registerNetworkCallback(wifiRequest, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val caps = cm.getNetworkCapabilities(network)
                    if (caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                        wifiNetworks[network] = resolveWifiRssi(context, caps)
                        val ssid = resolveWifiSsid(context, caps)
                        if (ssid.isNotEmpty()) wifiSsid = ssid
                        defaultNetworkIsCellularOnly = false
                    } else if (caps == null) {
                        wifiNetworks[network] = DEFAULT_VALID_WIFI_RSSI
                    }
                    recomputeAndDispatch()
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                        !networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    ) {
                        wifiNetworks[network] = resolveWifiRssi(context, networkCapabilities)
                        val ssid = resolveWifiSsid(context, networkCapabilities)
                        if (ssid.isNotEmpty()) wifiSsid = ssid
                        if (isEligibleWifiCapabilities(networkCapabilities)) {
                            defaultNetworkIsCellularOnly = false
                        }
                    } else {
                        wifiNetworks.remove(network)
                    }
                    recomputeAndDispatch()
                }

                override fun onLost(network: Network) {
                    wifiNetworks.remove(network)
                    refreshActiveWifi(context, dispatch = false)
                    recomputeAndDispatch()
                }
            })

            // 跟踪默认路由是否只走蜂窝，避免后台未验证的 Wi-Fi 遮住蜂窝制式。
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    activeDefaultNetwork = network
                    val caps = cm.getNetworkCapabilities(network) ?: return
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        val ssid = resolveWifiSsid(context, caps)
                        if (ssid.isNotEmpty()) wifiSsid = ssid
                    }
                    updateDefaultNetworkTransport(caps)
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    activeDefaultNetwork = network
                    if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        val ssid = resolveWifiSsid(context, networkCapabilities)
                        if (ssid.isNotEmpty()) wifiSsid = ssid
                    }
                    updateDefaultNetworkTransport(networkCapabilities)
                }

                override fun onLost(network: Network) {
                    if (activeDefaultNetwork == network) {
                        activeDefaultNetwork = null
                        wifiFallbackRssi = null
                        wifiSsid = ""
                        defaultNetworkIsCellularOnly = false
                        lastTrafficBytes = -1L
                        lastTrafficTimeMs = 0L
                        networkSpeedBytesPerSec = -1L
                        recomputeAndDispatch()
                    }
                }
            })

            // 控制中心需显示所有活动 VPN。系统界面拥有 NETWORK_SETTINGS 权限，可以看到未覆盖自身 UID 的连接。
            val vpnRequest = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setIncludeOtherUidNetworks(true) }
                .build()
            cm.registerNetworkCallback(vpnRequest, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    vpnNetworks.add(network)
                    refreshVpn()
                }

                override fun onLost(network: Network) {
                    vpnNetworks.remove(network)
                    refreshVpn()
                }
            })
        }
    }

    private fun updateDefaultNetworkTransport(caps: NetworkCapabilities) {
        val cellularOnly = IosStatusRules.isCellularOnlyDefaultNetwork(
            hasCellularTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            hasWifiTransport = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        )
        if (cellularOnly) {
            wifiFallbackRssi = null
        }
        if (defaultNetworkIsCellularOnly != cellularOnly) {
            defaultNetworkIsCellularOnly = cellularOnly
            recomputeAndDispatch()
        } else if (cellularOnly) {
            recomputeAndDispatch()
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerTelephony(context: Context) {
        val subMgr = context.getSystemService(SubscriptionManager::class.java) ?: return
        val baseTel = context.getSystemService(TelephonyManager::class.java) ?: return

        val refreshSubs = {
            runCatching {
                defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
                val activeList = subMgr.activeSubscriptionInfoList.orEmpty()
                val activeIds = activeList.map { it.subscriptionId }.toSet()

                val staleIds = (activeCallbacks.keys + activeImsStateCallbacks.keys + activeImsRegCallbacks.keys + simMap.keys)
                    .filter { it !in activeIds }
                    .distinct()
                staleIds.forEach { subId ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        activeCallbacks.remove(subId)?.let { cb ->
                            runCatching { baseTel.createForSubscriptionId(subId).unregisterTelephonyCallback(cb) }
                        }
                    }
                    simOverrideTypeMap.remove(subId)
                    unregisterImsMonitoring(context, subId)
                    simMap.remove(subId)?.let { removed ->
                        if (activeList.none { it.simSlotIndex == removed.slotIndex }) {
                            vivoVowifiBySlot.remove(removed.slotIndex)
                        }
                    }
                }

                for (info in activeList) {
                    val subId = info.subscriptionId
                    val slot = info.simSlotIndex
                    val tm = baseTel.createForSubscriptionId(subId)
                    val simOp = runCatching { tm.simOperatorName }.getOrNull()
                    val simCarrierId = runCatching { tm.simCarrierIdName?.toString() }.getOrNull()
                    val wfcSpn = queryWfcSpnName(context, subId)
                    val displayName = info.displayName?.toString()
                    val resolvedCarrier = IosStatusRules.resolveCarrierName(
                        carrierName = info.carrierName?.toString(),
                        networkOperatorName = runCatching { tm.networkOperatorName }.getOrNull(),
                        simOperatorName = simOp,
                        simCarrierIdName = simCarrierId,
                        displayName = displayName
                    )
                    val resolvedHomeCarrier = IosStatusRules.resolveHomeCarrierName(
                        simOperatorName = simOp,
                        simCarrierIdName = simCarrierId,
                        wfcSpnName = wfcSpn,
                        displayName = displayName
                    )

                    if (!simMap.containsKey(subId)) {
                        val initLevel = runCatching { tm.signalStrength?.level ?: 4 }.getOrDefault(4).coerceIn(0, 4)
                        val initSs = runCatching { tm.serviceState }.getOrNull()
                        val initService = initSs?.let { it.state == ServiceState.STATE_IN_SERVICE } ?: true
                        val initCa = readCarrierAggregation(initSs)
                        val initBwCount = readBandwidthCount(initSs)
                        @Suppress("DEPRECATION")
                        val initNetType = runCatching { tm.dataNetworkType }.getOrDefault(0)
                        val initRat = IosStatusRules.formatTelephonyRat(
                            initNetType,
                            simOverrideTypeMap[subId] ?: 0,
                            initCa,
                            initBwCount
                        )
                        if (!vivoVowifiBySlot.containsKey(slot)) {
                            queryVivoVowifiStatus(subId)?.let { vivoVowifiBySlot[slot] = it }
                        }
                        simMap[subId] = SimSignalState(
                            subId = subId,
                            slotIndex = slot,
                            level = initLevel,
                            inService = initService,
                            isDataSim = subId == defaultDataSubId,
                            ratLabel = initRat,
                            carrierName = resolvedCarrier,
                            homeCarrierName = resolvedHomeCarrier,
                            networkType = initNetType,
                            carrierAggregation = initCa,
                            bandwidthCount = initBwCount
                        )
                    } else {
                        simMap[subId]?.let { cur ->
                            simMap[subId] = cur.copy(
                                slotIndex = slot,
                                isDataSim = subId == defaultDataSubId,
                                carrierName = resolvedCarrier.ifBlank { cur.carrierName },
                                homeCarrierName = resolvedHomeCarrier.ifBlank { cur.homeCarrierName }
                            )
                        }
                    }

                    if (!activeCallbacks.containsKey(subId) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val cb = object : TelephonyCallback(),
                            TelephonyCallback.SignalStrengthsListener,
                            TelephonyCallback.ServiceStateListener,
                            TelephonyCallback.DisplayInfoListener {

                            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                                val cur = simMap[subId] ?: return
                                simMap[subId] = cur.copy(level = signalStrength.level.coerceIn(0, 4))
                                recomputeAndDispatch()
                            }

                            override fun onServiceStateChanged(serviceState: ServiceState) {
                                val cur = simMap[subId] ?: return
                                val inSvc = serviceState.state == ServiceState.STATE_IN_SERVICE
                                val ca = readCarrierAggregation(serviceState)
                                val bwCount = readBandwidthCount(serviceState)
                                val refreshedCarrier = if (inSvc) {
                                    val subInfo = runCatching { subMgr.getActiveSubscriptionInfo(subId) }.getOrNull()
                                    val exactSubCarrier = subInfo?.carrierName?.toString()?.trim().orEmpty()
                                        .takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                                    val rawLong = runCatching {
                                        XposedHelpers.getObjectField(serviceState, "mOperatorAlphaLongRaw") as? String
                                    }.getOrNull()?.trim().orEmpty()
                                        .takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                                    val freshLong = serviceState.operatorAlphaLong?.toString()?.trim().orEmpty()
                                        .takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                                    val freshShort = serviceState.operatorAlphaShort?.toString()?.trim().orEmpty()
                                        .takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                                    exactSubCarrier
                                        ?: rawLong
                                        ?: freshLong
                                        ?: freshShort
                                        ?: cur.carrierName.takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                                        ?: IosStatusRules.resolveCarrierName(
                                            carrierName = null,
                                            networkOperatorName = null,
                                            simOperatorName = runCatching { tm.simOperatorName }.getOrNull(),
                                            simCarrierIdName = runCatching { tm.simCarrierIdName?.toString() }.getOrNull(),
                                            displayName = cur.carrierName
                                        )
                                } else {
                                    cur.carrierName.ifBlank {
                                        IosStatusRules.resolveCarrierName(
                                            carrierName = null,
                                            networkOperatorName = null,
                                            simOperatorName = runCatching { tm.simOperatorName }.getOrNull(),
                                            simCarrierIdName = runCatching { tm.simCarrierIdName?.toString() }.getOrNull(),
                                            displayName = null
                                        )
                                    }
                                }
                                val voiceTech = readRilVoiceRadioTech(serviceState)
                                val dataTech = readRilDataRadioTech(serviceState).takeIf { it > 0 } ?: cur.networkType
                                val nrVops = readNrVopsSupported(serviceState)
                                val rat = IosStatusRules.formatTelephonyRat(
                                    dataTech,
                                    simOverrideTypeMap[subId] ?: 0,
                                    ca,
                                    bwCount
                                )
                                simMap[subId] = cur.copy(
                                    inService = inSvc,
                                    networkType = dataTech,
                                    voiceNetworkType = voiceTech,
                                    nrVopsSupported = nrVops,
                                    carrierName = refreshedCarrier,
                                    carrierAggregation = ca,
                                    bandwidthCount = bwCount,
                                    ratLabel = rat
                                )
                                recomputeAndDispatch()
                            }

                            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                                val cur = simMap[subId] ?: return
                                val netType = telephonyDisplayInfo.networkType
                                val overrideType = telephonyDisplayInfo.overrideNetworkType
                                simOverrideTypeMap[subId] = overrideType
                                val rat = IosStatusRules.formatTelephonyRat(
                                    netType,
                                    overrideType,
                                    cur.carrierAggregation,
                                    cur.bandwidthCount
                                )
                                simMap[subId] = cur.copy(
                                    networkType = netType,
                                    ratLabel = rat
                                )
                                recomputeAndDispatch()
                            }
                        }
                        tm.registerTelephonyCallback(context.mainExecutor, cb)
                        activeCallbacks[subId] = cb
                    }

                    ensureImsMonitoring(context, subId)
                }
                refreshWfcEnabledSubs(context, activeIds)
                recomputeAndDispatch()
            }
        }

        refreshSubs()
        val listener = object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() {
                refreshSubs()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            subMgr.addOnSubscriptionsChangedListener(context.mainExecutor, listener)
        } else {
            @Suppress("DEPRECATION")
            subMgr.addOnSubscriptionsChangedListener(listener)
        }
    }

    private fun resolveVivoImsStateAction(context: Context): String {
        val cl = sysUiClassLoader ?: context.classLoader
        return runCatching {
            val adapterCls = XposedHelpers.findClass("android.telephony.FtTelephonyAdapter", cl)
            val ftTel = XposedHelpers.callStaticMethod(adapterCls, "getFtTelephony", context)
            (XposedHelpers.callMethod(ftTel, "getImsStateChangeBroadcast") as? String)
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_VIVO_IMS_STATE_ACTION
        }.getOrDefault(DEFAULT_VIVO_IMS_STATE_ACTION)
    }

    private fun queryVivoVowifiStatus(subId: Int): Boolean? {
        val cl = sysUiClassLoader ?: appContext?.classLoader ?: return null
        return runCatching {
            val helperCls = XposedHelpers.findClass(CLS_SIM_AND_NETWORK_HELPER, cl)
            XposedHelpers.callStaticMethod(helperCls, "getVowifiStatus", subId) as? Boolean
        }.getOrNull()
    }

    @SuppressLint("MissingPermission")
    private fun queryWfcSpnName(context: Context, subId: Int): String? {
        return runCatching {
            val ccm = context.getSystemService(CarrierConfigManager::class.java) ?: return null
            ccm.getConfigForSubId(subId)?.getString(KEY_WFC_SPN_STRING)
        }.getOrNull()
    }

    private fun ensureImsMonitoring(context: Context, subId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ensureImsStateCallbackApi33(context, subId)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ensureImsRegCallbackApi30(context, subId)
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    @SuppressLint("MissingPermission")
    private fun ensureImsStateCallbackApi33(context: Context, subId: Int) {
        if (activeImsStateCallbacks.containsKey(subId)) return
        runCatching {
            val imsManager = context.getSystemService(ImsManager::class.java) ?: return
            val mmTel = imsManager.getImsMmTelManager(subId)
            val stateCb = object : ImsStateCallback() {
                override fun onAvailable() {
                    ensureImsRegCallbackApi30(context, subId)
                }

                override fun onUnavailable(reason: Int) {
                    unregisterImsRegCallbackApi30(context, subId)
                    if (imsRegMap.remove(subId) != null) {
                        recomputeAndDispatch()
                    }
                }

                override fun onError() {
                    unregisterImsRegCallbackApi30(context, subId)
                    if (imsRegMap.remove(subId) != null) {
                        recomputeAndDispatch()
                    }
                }
            }
            mmTel.registerImsStateCallback(context.mainExecutor, stateCb)
            activeImsStateCallbacks[subId] = stateCb
        }.onFailure {
            XposedBridge.log("StatusOS: registerImsStateCallback(subId=$subId) failed: $it")
            ensureImsRegCallbackApi30(context, subId)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @SuppressLint("MissingPermission")
    private fun ensureImsRegCallbackApi30(context: Context, subId: Int) {
        if (activeImsRegCallbacks.containsKey(subId)) return
        runCatching {
            val imsManager = context.getSystemService(ImsManager::class.java) ?: return
            val mmTel = imsManager.getImsMmTelManager(subId)
            val regCb = object : RegistrationManager.RegistrationCallback() {
                override fun onRegistered(attributes: ImsRegistrationAttributes) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val regTech = runCatching {
                            XposedHelpers.callMethod(attributes, "getRegistrationTechnology") as? Int
                        }.getOrNull()
                        imsRegMap[subId] = ImsRegSnapshot(
                            transportType = attributes.transportType,
                            attributeFlags = attributes.attributeFlags,
                            regTech = regTech
                        )
                        recomputeAndDispatch()
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onRegistered(imsTransportType: Int) {
                    imsRegMap[subId] = ImsRegSnapshot(transportType = imsTransportType)
                    recomputeAndDispatch()
                }

                override fun onUnregistered(info: ImsReasonInfo) {
                    val changed = imsRegMap.remove(subId) != null
                    val slot = simMap[subId]?.slotIndex
                    val clearedVivo = slot != null && vivoVowifiBySlot.put(slot, false) == true
                    if (changed || clearedVivo) {
                        recomputeAndDispatch()
                    }
                }
            }
            mmTel.registerImsRegistrationCallback(context.mainExecutor, regCb)
            activeImsRegCallbacks[subId] = regCb
        }.onFailure {
            XposedBridge.log("StatusOS: registerImsRegistrationCallback(subId=$subId) failed: $it")
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    // 与注册回调相同，这段代码运行在拥有电话权限的系统界面进程中。
    @SuppressLint("MissingPermission")
    private fun unregisterImsRegCallbackApi30(context: Context, subId: Int) {
        val regCb = activeImsRegCallbacks.remove(subId) as? RegistrationManager.RegistrationCallback ?: return
        runCatching {
            context.getSystemService(ImsManager::class.java)
                ?.getImsMmTelManager(subId)
                ?.unregisterImsRegistrationCallback(regCb)
        }
    }

    private fun unregisterImsMonitoring(context: Context, subId: Int) {
        imsRegMap.remove(subId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            unregisterImsRegCallbackApi30(context, subId)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val stateCb = activeImsStateCallbacks.remove(subId) as? ImsStateCallback
            if (stateCb != null) {
                runCatching {
                    context.getSystemService(ImsManager::class.java)
                        ?.getImsMmTelManager(subId)
                        ?.unregisterImsStateCallback(stateCb)
                }
            }
        }
    }

    private fun resolveEffectiveWifiCallingMode(sim: SimSignalState): WifiCallingMode {
        val snap = imsRegMap[sim.subId]
        val vivoWfc = vivoVowifiBySlot[sim.slotIndex] == true
        return IosStatusRules.resolveWifiCallingMode(
            imsTransportType = snap?.transportType,
            imsAttributeFlags = snap?.attributeFlags ?: 0,
            imsRegistrationTech = snap?.regTech,
            vivoVowifi = vivoWfc
        )
    }

    private fun readCarrierAggregation(serviceState: ServiceState?): Boolean {
        if (serviceState == null) return false
        return runCatching {
            XposedHelpers.callMethod(serviceState, "isUsingCarrierAggregation") as? Boolean
        }.getOrDefault(false) ?: false
    }

    private fun readBandwidthCount(serviceState: ServiceState?): Int {
        if (serviceState == null) return 0
        return runCatching {
            serviceState.cellBandwidths?.count { it > 0 } ?: 0
        }.getOrDefault(0)
    }

    private fun readRilVoiceRadioTech(serviceState: ServiceState?): Int {
        if (serviceState == null) return 0
        return runCatching {
            XposedHelpers.callMethod(serviceState, "getRilVoiceRadioTechnology") as? Int
        }.getOrNull() ?: 0
    }

    private fun readRilDataRadioTech(serviceState: ServiceState?): Int {
        if (serviceState == null) return 0
        return runCatching {
            XposedHelpers.callMethod(serviceState, "getRilDataRadioTechnology") as? Int
        }.getOrNull() ?: 0
    }

    private fun readNrVopsSupported(serviceState: ServiceState?): Boolean {
        if (serviceState == null) return false
        return runCatching {
            val regs = XposedHelpers.callMethod(serviceState, "getNetworkRegistrationInfoList") as? List<*> ?: return@runCatching false
            for (reg in regs) {
                val dataInfo = runCatching { XposedHelpers.callMethod(reg, "getDataSpecificInfo") }.getOrNull() ?: continue
                val vopsInfo = runCatching { XposedHelpers.callMethod(dataInfo, "getVopsSupportInfo") }.getOrNull() ?: continue
                if (vopsInfo.javaClass.name.contains("NrVopsSupportInfo")) {
                    val vops = runCatching { XposedHelpers.callMethod(vopsInfo, "getVopsSupport") as? Int }.getOrNull()
                        ?: runCatching { XposedHelpers.getIntField(vopsInfo, "mVopsSupport") }.getOrNull()
                    if (vops == 1 || vops == 2) return@runCatching true
                }
            }
            false
        }.getOrDefault(false)
    }

    private fun resolveEffectiveVoiceService(sim: SimSignalState, wfcMode: WifiCallingMode): VoiceServiceType {
        val snap = imsRegMap[sim.subId]
        return IosStatusRules.resolveVoiceService(
            imsTransportType = snap?.transportType,
            imsRegistrationTech = snap?.regTech,
            networkType = sim.networkType,
            wifiCallingMode = wfcMode,
            voiceNetworkType = sim.voiceNetworkType,
            nrVopsSupported = sim.nrVopsSupported
        )
    }

    private fun syncSpeedPolling() {
        val enabled = hookConfig?.let { it.isEnabled() && it.isShowNetworkSpeed() } == true
        if (!enabled || !screenInteractive) {
            stopSpeedPolling(clearValue = !enabled)
            return
        }
        if (speedPolling) return
        speedPolling = true
        lastTrafficBytes = -1L
        lastTrafficTimeMs = 0L
        mainHandler.removeCallbacks(speedPollRunnable)
        mainHandler.post(speedPollRunnable)
    }

    private fun stopSpeedPolling(clearValue: Boolean) {
        speedPolling = false
        mainHandler.removeCallbacks(speedPollRunnable)
        lastTrafficBytes = -1L
        lastTrafficTimeMs = 0L
        if (clearValue && networkSpeedBytesPerSec >= 0L) {
            networkSpeedBytesPerSec = -1L
            recomputeAndDispatch()
        }
    }

    private fun sampleNetworkSpeed() {
        if (!hasActiveInternet()) {
            lastTrafficBytes = -1L
            lastTrafficTimeMs = 0L
            if (networkSpeedBytesPerSec != -1L) {
                networkSpeedBytesPerSec = -1L
                recomputeAndDispatch()
            }
            return
        }
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx == TrafficStats.UNSUPPORTED.toLong() || tx == TrafficStats.UNSUPPORTED.toLong()) {
            if (networkSpeedBytesPerSec != -1L) {
                networkSpeedBytesPerSec = -1L
                recomputeAndDispatch()
            }
            return
        }
        val total = rx + tx
        val now = SystemClock.elapsedRealtime()
        val prevBytes = lastTrafficBytes
        val prevTime = lastTrafficTimeMs
        lastTrafficBytes = total
        lastTrafficTimeMs = now
        val nextSpeed = if (prevBytes < 0L || prevTime <= 0L || now <= prevTime || total < prevBytes) {
            0L
        } else {
            ((total - prevBytes) * 1000L) / (now - prevTime)
        }
        if (nextSpeed != networkSpeedBytesPerSec) {
            networkSpeedBytesPerSec = nextSpeed
            recomputeAndDispatch()
        }
    }

    private fun refreshVpn() {
        val active = vpnNetworks.isNotEmpty()
        if (active != vpnActive) {
            vpnActive = active
            recomputeAndDispatch()
        }
    }

    private fun readIndicators(context: Context): Boolean {
        val focus = runCatching { Settings.Global.getInt(context.contentResolver, "zen_mode", 0) != 0 }.getOrDefault(false)
        val ringerMode = runCatching {
            context.getSystemService(AudioManager::class.java)?.ringerMode
        }.getOrNull()
        val silent = ringerMode == AudioManager.RINGER_MODE_SILENT
        val vibrate = ringerMode == AudioManager.RINGER_MODE_VIBRATE
        val changed = focus != focusOn || silent != silentOn || vibrate != vibrateOn
        focusOn = focus
        silentOn = silent
        vibrateOn = vibrate
        return changed
    }

    private fun refreshIndicators(context: Context) {
        if (!readIndicators(context)) return
        recomputeAndDispatch()
        mainHandler.post { onIndicatorsChanged?.invoke() }
    }

    private fun readRotationLock(context: Context) {
        rotationLocked = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 0
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun readMobileDataEnabled(context: Context): Boolean {
        val dataSubId = defaultDataSubId.takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID && it >= 0 }
        val telEnabled = runCatching {
            val baseTel = context.getSystemService(TelephonyManager::class.java) ?: return@runCatching null
            val tel = if (dataSubId != null) baseTel.createForSubscriptionId(dataSubId) else baseTel
            tel.isDataEnabled
        }.getOrNull()
        val settingsEnabled = runCatching {
            val cr = context.contentResolver
            if (dataSubId != null) {
                Settings.Global.getInt(cr, "mobile_data$dataSubId", Settings.Global.getInt(cr, "mobile_data", 1)) != 0
            } else {
                Settings.Global.getInt(cr, "mobile_data", 1) != 0
            }
        }.getOrNull()
        val enabled = telEnabled ?: settingsEnabled ?: true
        val changed = mobileDataEnabled != enabled
        mobileDataEnabled = enabled
        return changed
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerReceiversAndObservers(context: Context) {
        runCatching {
            readMobileDataEnabled(context)
            val dataObserver = object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    if (readMobileDataEnabled(context)) {
                        recomputeAndDispatch()
                    }
                }
            }
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor("mobile_data"),
                false,
                dataObserver
            )
            val dataSubId = defaultDataSubId
            if (dataSubId != SubscriptionManager.INVALID_SUBSCRIPTION_ID && dataSubId >= 0) {
                context.contentResolver.registerContentObserver(
                    Settings.Global.getUriFor("mobile_data$dataSubId"),
                    false,
                    dataObserver
                )
            }
        }
        runCatching {
            readIndicators(context)
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor("zen_mode"),
                false,
                object : ContentObserver(mainHandler) {
                    override fun onChange(selfChange: Boolean) {
                        refreshIndicators(context)
                    }
                }
            )
        }
        runCatching {
            readRotationLock(context)
            context.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                false,
                object : ContentObserver(mainHandler) {
                    override fun onChange(selfChange: Boolean) {
                        readRotationLock(context)
                        invalidateBatteryViews()
                    }
                }
            )
        }
        runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON),
                false,
                object : ContentObserver(mainHandler) {
                    override fun onChange(selfChange: Boolean) {
                        readAirplaneMode(context)
                        recomputeAndDispatch()
                    }
                }
            )
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction("android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED")
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.RSSI_CHANGED_ACTION)
            addAction(IosBarConfig.ACTION_RELOAD_CONFIG)
            if (BuildConfig.DEBUG) {
                addAction(IosBarConfig.ACTION_PREVIEW_OVERRIDE)
            }
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(ACTION_INTERNAL_RINGER_MODE_CHANGED)
            addAction(vivoImsStateAction)
            addAction(IosBarConfig.ACTION_WFC_FORCE_REQUEST)
            addAction(IosBarConfig.ACTION_WFC_STATUS_REQUEST)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_AIRPLANE_MODE_CHANGED -> {
                        readAirplaneMode(context)
                        recomputeAndDispatch()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        screenInteractive = true
                        syncSpeedPolling()
                    }
                    Intent.ACTION_SCREEN_OFF -> {
                        screenInteractive = false
                        stopSpeedPolling(clearValue = false)
                    }
                    "android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED" -> {
                        defaultDataSubId = SubscriptionManager.getDefaultDataSubscriptionId()
                        simMap.keys.forEach { id ->
                            simMap[id]?.let { cur ->
                                simMap[id] = cur.copy(isDataSim = id == defaultDataSubId)
                            }
                        }
                        recomputeAndDispatch()
                    }
                    WifiManager.WIFI_STATE_CHANGED_ACTION -> {
                        val wifiState = intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                        if (wifiState == WifiManager.WIFI_STATE_DISABLED ||
                            wifiState == WifiManager.WIFI_STATE_DISABLING
                        ) {
                            wifiNetworks.clear()
                            wifiFallbackRssi = null
                            recomputeAndDispatch()
                        } else if (wifiState == WifiManager.WIFI_STATE_ENABLED) {
                            refreshActiveWifi(context, dispatch = true)
                        }
                    }
                    WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                        @Suppress("DEPRECATION")
                        val info = intent.getParcelableExtra<android.net.NetworkInfo>(WifiManager.EXTRA_NETWORK_INFO)
                        if (info != null && !info.isConnected) {
                            wifiFallbackRssi = null
                            wifiNetworks.clear()
                            recomputeAndDispatch()
                        } else {
                            refreshActiveWifi(context, dispatch = true)
                        }
                    }
                    WifiManager.RSSI_CHANGED_ACTION -> {
                        val newRssi = intent.getIntExtra(WifiManager.EXTRA_NEW_RSSI, Int.MIN_VALUE)
                        if (IosStatusRules.isValidWifiRssi(newRssi)) {
                            if (wifiFallbackRssi != null) {
                                wifiFallbackRssi = newRssi
                            }
                            if (wifiNetworks.size == 1) {
                                wifiNetworks.keys.firstOrNull()?.let { sole ->
                                    wifiNetworks[sole] = newRssi
                                }
                            }
                            recomputeAndDispatch()
                        }
                    }
                    IosBarConfig.ACTION_RELOAD_CONFIG -> {
                        hookConfig?.forceReload()
                        syncSpeedPolling()
                        onConfigReloaded?.invoke()
                        recomputeAndDispatch()
                        invalidateBatteryViews()
                    }
                    IosBarConfig.ACTION_PREVIEW_OVERRIDE -> {
                        if (BuildConfig.DEBUG) handlePreviewOverride(intent)
                    }
                    AudioManager.RINGER_MODE_CHANGED_ACTION, ACTION_INTERNAL_RINGER_MODE_CHANGED -> {
                        refreshIndicators(context)
                    }
                    vivoImsStateAction -> {
                        val slotId = intent.getIntExtra("phone", -1)
                        if (slotId >= 0) {
                            val voWifi = intent.getBooleanExtra("VoWiFi", false)
                            if (vivoVowifiBySlot.put(slotId, voWifi) != voWifi) {
                                recomputeAndDispatch()
                            }
                        }
                    }
                    IosBarConfig.ACTION_WFC_STATUS_REQUEST -> {
                        if (WifiCallingKickController.isAuthorizedCaller(intent)) {
                            val listening = intent.getBooleanExtra(IosBarConfig.EXTRA_TILE_LISTENING, true)
                            wfcTileListening = listening
                            extractReplyMessenger(intent)?.let { wfcReplyMessenger = it }
                            if (listening) {
                                refreshVivoVowifiStates()
                                refreshWfcEnabledSubs(context, simMap.keys)
                                WifiCallingModeOverride.dropStale(context, simMap.keys)
                                XposedBridge.log("StatusOS: Loaded Wi-Fi Calling tile state for ${currentState.sims.size} SIM(s)")
                                broadcastWfcTileState(context, currentState, force = true)
                            }
                        }
                    }
                    IosBarConfig.ACTION_WFC_FORCE_REQUEST -> {
                        if (WifiCallingKickController.isAuthorizedCaller(intent)) {
                            wfcTileListening = intent.getBooleanExtra(IosBarConfig.EXTRA_TILE_LISTENING, true)
                            extractReplyMessenger(intent)?.let { wfcReplyMessenger = it }
                            val enable = intent.getBooleanExtra(IosBarConfig.EXTRA_WFC_FORCE_ENABLE, true)
                            XposedBridge.log("StatusOS: WFC force req received (enable=$enable)")
                            handleWfcForceRequest(context, enable)
                        }
                    }
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
    }

    private fun handlePreviewOverride(intent: Intent) {
        if (intent.getBooleanExtra("clear", false)) {
            previewOverride = PreviewOverride()
            recomputeAndDispatch()
            invalidateBatteryViews()
            mainHandler.post { onIndicatorsChanged?.invoke() }
            return
        }
        val current = previewOverride
        previewOverride = PreviewOverride(
            active = true,
            dualSim = if (intent.hasExtra("dual_sim")) intent.getBooleanExtra("dual_sim", false) else current.dualSim,
            sim1Level = if (intent.hasExtra("sim1_level")) intent.getIntExtra("sim1_level", 4) else current.sim1Level,
            sim2Level = if (intent.hasExtra("sim2_level")) intent.getIntExtra("sim2_level", 3) else current.sim2Level,
            sim1InService = if (intent.hasExtra("sim1_in_service")) intent.getBooleanExtra("sim1_in_service", true) else current.sim1InService,
            sim2InService = if (intent.hasExtra("sim2_in_service")) intent.getBooleanExtra("sim2_in_service", true) else current.sim2InService,
            sim1Carrier = if (intent.hasExtra("sim1_carrier")) intent.getStringExtra("sim1_carrier") else current.sim1Carrier,
            sim2Carrier = if (intent.hasExtra("sim2_carrier")) intent.getStringExtra("sim2_carrier") else current.sim2Carrier,
            sim1Wfc = if (intent.hasExtra("sim1_wfc")) parsePreviewWfc(intent.getStringExtra("sim1_wfc")) else current.sim1Wfc,
            sim2Wfc = if (intent.hasExtra("sim2_wfc")) parsePreviewWfc(intent.getStringExtra("sim2_wfc")) else current.sim2Wfc,
            wifiConnected = if (intent.hasExtra("wifi_connected")) intent.getBooleanExtra("wifi_connected", true) else current.wifiConnected,
            wifiLevel = if (intent.hasExtra("wifi_level")) intent.getIntExtra("wifi_level", 3) else current.wifiLevel,
            rat = if (intent.hasExtra("rat")) intent.getStringExtra("rat") else current.rat,
            airplane = if (intent.hasExtra("airplane")) intent.getBooleanExtra("airplane", false) else current.airplane,
            batLevel = if (intent.hasExtra("bat_level")) intent.getIntExtra("bat_level", 75) else current.batLevel,
            batCharging = if (intent.hasExtra("bat_charging")) intent.getBooleanExtra("bat_charging", false) else current.batCharging,
            batPowerSave = if (intent.hasExtra("bat_powersave")) intent.getBooleanExtra("bat_powersave", false) else current.batPowerSave,
            focus = if (intent.hasExtra("focus")) intent.getBooleanExtra("focus", false) else current.focus,
            silent = if (intent.hasExtra("silent")) intent.getBooleanExtra("silent", false) else current.silent,
            vibrate = if (intent.hasExtra("vibrate")) intent.getBooleanExtra("vibrate", false) else current.vibrate,
            speedBps = if (intent.hasExtra("speed_bps")) intent.getLongExtra("speed_bps", -1L) else current.speedBps,
            voiceService = if (intent.hasExtra("voice_service")) {
                when (intent.getStringExtra("voice_service")?.trim()?.lowercase()) {
                    "vonr", "vo5g" -> VoiceServiceType.VONR
                    "volte" -> VoiceServiceType.VOLTE
                    else -> VoiceServiceType.NONE
                }
            } else current.voiceService
        )
        recomputeAndDispatch()
        invalidateBatteryViews()
        mainHandler.post { onIndicatorsChanged?.invoke() }
    }

    private fun refreshVivoVowifiStates() {
        var changed = false
        for (sim in simMap.values) {
            val live = queryVivoVowifiStatus(sim.subId) ?: continue
            if (vivoVowifiBySlot.put(sim.slotIndex, live) != live) {
                changed = true
            }
        }
        if (changed) {
            recomputeAndDispatch()
        }
    }

    private fun refreshWfcEnabledSubs(context: Context, subIds: Collection<Int>) {
        val enabled = WifiCallingKickController.queryWfcEnabledSubIds(context, subIds)
        wfcEnabledSubIds.clear()
        wfcEnabledSubIds.addAll(enabled)
    }

    private fun handleWfcForceRequest(context: Context, enable: Boolean) {
        refreshVivoVowifiStates()
        refreshWfcEnabledSubs(context, simMap.keys)
        val snapshot = currentState
        if (!enable) {
            WifiCallingModeOverride.forcedSubId(context, simMap.keys)?.let {
                WifiCallingModeOverride.restore(context, it)
            }
            WifiCallingKickController.clearLastResult()
            broadcastWfcTileState(context, snapshot, force = true)
            return
        }
        val target = IosStatusRules.selectWifiCallingTargetSim(snapshot.sims, wfcEnabledSubIds)
            ?.takeIf { it.subId in wfcEnabledSubIds }
        if (target == null) {
            broadcastWfcTileState(context, snapshot, force = true)
            return
        }
        WifiCallingKickController.startKick(
            context = context,
            targetSim = target!!,
            stateProvider = { currentState },
            onStateChanged = {
                mainHandler.post {
                    refreshVivoVowifiStates()
                    refreshWfcEnabledSubs(context, simMap.keys)
                    broadcastWfcTileState(context, currentState, force = true)
                }
            },
            onPollFallback = { refreshVivoVowifiStates() }
        )
    }

    @Suppress("DEPRECATION")
    private fun extractReplyMessenger(intent: Intent?): Messenger? {
        if (intent == null) return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(IosBarConfig.EXTRA_REPLY_MESSENGER, Messenger::class.java)
            } else {
                intent.getParcelableExtra(IosBarConfig.EXTRA_REPLY_MESSENGER)
            }
        }.getOrNull()
    }

    /**
     * OriginOS 可能在点击磁贴约 5 秒后冻结模块进程，即使磁贴仍保持绑定，广播也会无限延迟。
     * 更新前沿用系统自定义磁贴的解冻接口。
     */
    private fun unfreezeModuleApp(context: Context) {
        val am = runCatching { context.getSystemService(ActivityManager::class.java) }.getOrNull() ?: return
        if (!freezeApiResolved) {
            freezeApiResolved = true
            isFrozenPackageMethod = runCatching {
                ActivityManager::class.java.getDeclaredMethod("isFrozenPackage", String::class.java)
                    .apply { isAccessible = true }
            }.getOrNull()
            forceUnfreezePackageMethod = runCatching {
                ActivityManager::class.java.getDeclaredMethod("forceUnfreezePackage", String::class.java)
                    .apply { isAccessible = true }
            }.getOrNull()
            if (isFrozenPackageMethod == null || forceUnfreezePackageMethod == null) {
                XposedBridge.log("StatusOS: ActivityManager unfreeze methods unavailable")
            }
        }
        val isFrozenFn = isFrozenPackageMethod ?: return
        val unfreezeFn = forceUnfreezePackageMethod ?: return
        runCatching {
            val frozen = (isFrozenFn.invoke(am, IosBarConfig.MODULE_PACKAGE) as? Boolean) == true
            if (frozen) {
                val res = unfreezeFn.invoke(am, IosBarConfig.MODULE_PACKAGE)
                XposedBridge.log("StatusOS: unfroze module app for WFC tile sync (result=$res)")
            }
        }
    }

    private fun broadcastWfcTileState(context: Context, state: NetworkDisplayState, force: Boolean = false) {
        val kicking = WifiCallingKickController.isKicking()
        val stage = WifiCallingKickController.currentStage
        val ordered = IosStatusRules.orderSimsForIos(state.sims)
        val activeWfcSim = ordered.firstOrNull { it.wifiCallingMode != WifiCallingMode.NONE }
        val hasUnregisteredWfcSim = ordered.any {
            it.subId in wfcEnabledSubIds && it.wifiCallingMode == WifiCallingMode.NONE
        }
        if (activeWfcSim != null && !hasUnregisteredWfcSim && !kicking) {
            WifiCallingKickController.clearLastResult()
        }
        val forcedSubId = WifiCallingModeOverride.forcedSubId(context, simMap.keys)
        val forcedSim = forcedSubId?.let { id -> ordered.firstOrNull { it.subId == id } }
        val targetSim = forcedSim ?: IosStatusRules.selectWifiCallingTargetSim(state.sims, wfcEnabledSubIds)
        val active = activeWfcSim != null
        val targetSubId = when {
            kicking && WifiCallingKickController.kickingTargetSubId > 0 -> WifiCallingKickController.kickingTargetSubId
            targetSim != null -> targetSim.subId
            else -> -1
        }
        val carrierLabel = when {
            activeWfcSim != null && !hasUnregisteredWfcSim -> IosStatusRules.formatControlCenterCarrier(activeWfcSim)
            kicking && WifiCallingKickController.kickingTargetCarrier.isNotBlank() ->
                WifiCallingKickController.kickingTargetCarrier
            targetSim != null -> targetSim.homeCarrierName
                .ifBlank { IosStatusRules.stripWifiCallingSuffix(targetSim.carrierName) }
            else -> ""
        }
        val lastResult = if (active && !hasUnregisteredWfcSim) "" else WifiCallingKickController.lastResult
        mainHandler.removeCallbacks(clearWfcResultRunnable)
        if (!kicking && lastResult.isNotBlank()) {
            mainHandler.postDelayed(clearWfcResultRunnable, WFC_RESULT_DISPLAY_MS)
        }
        val key = "$active|$hasUnregisteredWfcSim|$kicking|$stage|$targetSubId|$carrierLabel|$lastResult|${state.wifiConnected}|${forcedSubId != null}"
        if (!force && key == lastBroadcastTileKey) return
        lastBroadcastTileKey = key

        val shouldDeliverNow = wfcTileListening || kicking || force
        if (!shouldDeliverNow) return

        unfreezeModuleApp(context)

        val payload = Bundle().apply {
            putBoolean(IosBarConfig.EXTRA_WFC_ACTIVE, active)
            putBoolean(IosBarConfig.EXTRA_WFC_KICKING, kicking)
            putInt(IosBarConfig.EXTRA_WFC_STAGE, stage)
            putInt(IosBarConfig.EXTRA_WFC_TARGET_SUB_ID, targetSubId)
            putString(IosBarConfig.EXTRA_WFC_CARRIER_LABEL, carrierLabel)
            putString(IosBarConfig.EXTRA_WFC_LAST_RESULT, lastResult)
            putBoolean(IosBarConfig.EXTRA_WFC_WIFI_CONNECTED, state.wifiConnected)
            putBoolean(IosBarConfig.EXTRA_WFC_HAS_UNREGISTERED, hasUnregisteredWfcSim)
            putBoolean(IosBarConfig.EXTRA_WFC_FORCED, forcedSubId != null)
        }

        // 优先通过 Binder Messenger 直接送达，避免广播队列的 INFINITE_DEFER。
        val messenger = wfcReplyMessenger
        if (messenger != null) {
            val delivered = try {
                messenger.send(Message.obtain(null, IosBarConfig.MSG_WFC_STATUS_CHANGED).apply { data = payload })
                true
            } catch (_: RemoteException) {
                wfcReplyMessenger = null
                false
            } catch (_: Throwable) {
                false
            }
            if (delivered) return
        }

        val runtimeIntent = Intent(IosBarConfig.ACTION_WFC_STATUS_CHANGED).apply {
            setPackage(IosBarConfig.MODULE_PACKAGE)
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND or Intent.FLAG_RECEIVER_REGISTERED_ONLY)
            putExtras(payload)
        }
        runCatching { context.sendBroadcast(runtimeIntent) }
    }

    private fun parsePreviewWfc(raw: String?): WifiCallingMode = when (raw?.trim()?.lowercase()) {
        "wifi", "wfc", "iwlan", "true", "1" -> WifiCallingMode.WIFI
        "cellular", "cell", "cross_sim", "backup" -> WifiCallingMode.CELLULAR_DATA
        else -> WifiCallingMode.NONE
    }

    private fun recomputeAndDispatch() {
        val ov = previewOverride
        val baseSims = simMap.values
            .sortedBy { it.slotIndex }
            .map { sim ->
                val wfcMode = resolveEffectiveWifiCallingMode(sim)
                val voice = resolveEffectiveVoiceService(sim, wfcMode)
                sim.copy(wifiCallingMode = wfcMode, voiceService = voice)
            }
        val resolvedSims = if (!ov.active) {
            baseSims
        } else {
            val wantDual = ov.dualSim ?: (baseSims.size >= 2)
            val rat = ov.rat ?: baseSims.firstOrNull()?.ratLabel ?: "5G"
            val s1Carrier = ov.sim1Carrier
                ?: baseSims.getOrNull(0)?.carrierName
                    ?.takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                ?: "China Telecom"
            val s2Carrier = ov.sim2Carrier
                ?: baseSims.getOrNull(1)?.carrierName
                    ?.takeUnless { IosStatusRules.isEmergencyOrNoServiceLabel(it) }
                ?: "T-Mobile"
            val s1 = SimSignalState(
                subId = 1001,
                slotIndex = 0,
                level = (ov.sim1Level ?: 4).coerceIn(0, 4),
                inService = ov.sim1InService ?: true,
                isDataSim = true,
                ratLabel = rat,
                carrierName = s1Carrier,
                homeCarrierName = s1Carrier,
                wifiCallingMode = ov.sim1Wfc ?: WifiCallingMode.NONE,
                voiceService = ov.voiceService ?: VoiceServiceType.NONE
            )
            if (wantDual) {
                val s2 = SimSignalState(
                    subId = 1002,
                    slotIndex = 1,
                    level = (ov.sim2Level ?: 3).coerceIn(0, 4),
                    inService = ov.sim2InService ?: true,
                    isDataSim = false,
                    ratLabel = rat,
                    carrierName = s2Carrier,
                    homeCarrierName = s2Carrier,
                    wifiCallingMode = ov.sim2Wfc ?: WifiCallingMode.NONE,
                    voiceService = ov.voiceService ?: VoiceServiceType.NONE
                )
                listOf(s1, s2)
            } else {
                listOf(s1)
            }
        }

        val wifiEnabled = appContext?.let { ctx ->
            readMobileDataEnabled(ctx)
            runCatching { ctx.getSystemService(WifiManager::class.java)?.isWifiEnabled ?: false }.getOrDefault(false)
        } ?: false
        val effectiveRssis = if (!wifiEnabled) {
            emptyList()
        } else if (wifiNetworks.isNotEmpty()) {
            wifiNetworks.values
        } else {
            wifiFallbackRssi?.let { listOf(it) }.orEmpty()
        }
        val (resolvedWifiConnected, resolvedWifiLevel) = IosStatusRules.resolveEffectiveWifiState(
            wifiRssis = effectiveRssis,
            defaultNetworkIsCellularOnly = defaultNetworkIsCellularOnly
        )
        val effectiveSpeed = if (hasActiveInternet()) networkSpeedBytesPerSec else -1L
        val effectiveWifiConnected = ov.wifiConnected ?: resolvedWifiConnected
        val next = NetworkDisplayState(
            airplaneMode = ov.airplane ?: airplaneMode,
            wifiConnected = effectiveWifiConnected,
            wifiLevel = ov.wifiLevel ?: resolvedWifiLevel,
            wifiSsid = if (effectiveWifiConnected) wifiSsid else "",
            sims = resolvedSims,
            vpnActive = vpnActive,
            focusOn = ov.focus ?: focusOn,
            silentOn = ov.silent ?: silentOn,
            vibrateOn = ov.vibrate ?: vibrateOn,
            networkSpeedBytesPerSec = ov.speedBps ?: effectiveSpeed,
            mobileDataEnabled = mobileDataEnabled
        )
        currentState = next

        mainHandler.post {
            synchronized(networkViews) {
                val it = networkViews.iterator()
                while (it.hasNext()) {
                    val v = it.next().get()
                    if (v == null) {
                        it.remove()
                    } else {
                        v.updateState(next)
                    }
                }
            }
            onNetworkStateChanged?.invoke(next)
            appContext?.let { ctx -> broadcastWfcTileState(ctx, next) }
        }
    }

    private fun invalidateBatteryViews() {
        mainHandler.post {
            val snapshot = synchronized(batteryViews) { batteryViews.keys.toList() }
            snapshot.forEach { v ->
                v.requestLayout()
                v.invalidate()
            }
        }
    }

    private const val ACTION_INTERNAL_RINGER_MODE_CHANGED = "android.media.INTERNAL_RINGER_MODE_CHANGED_ACTION"
    private const val DEFAULT_VIVO_IMS_STATE_ACTION = "vivo.intent.action.IMS_SERVICE_STATE"
    private const val CLS_SIM_AND_NETWORK_HELPER = "com.vivo.systemui.statusbar.network.SIMAndNetworkHelper"
    private const val KEY_WFC_SPN_STRING = "wfc_spn_string"
    private const val WFC_RESULT_DISPLAY_MS = 10_000L
    private const val NETWORK_SPEED_INTERVAL_MS = 1_500L
    private const val DEFAULT_VALID_WIFI_RSSI = -60
}
