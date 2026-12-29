package io.github.lyfofashu05.statusos.xposed

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.config.HookConfig
import io.github.lyfofashu05.statusos.model.BatteryDisplayState
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.LeadingAccessory
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import io.github.lyfofashu05.statusos.xposed.ui.IosBatteryDrawer
import io.github.lyfofashu05.statusos.xposed.ui.IosControlCenterHeaderView
import io.github.lyfofashu05.statusos.xposed.ui.IosControlCenterRenderer
import io.github.lyfofashu05.statusos.xposed.ui.IosNetworkClusterView
import io.github.lyfofashu05.statusos.xposed.ui.IosStatusAccessorySpan
import io.github.lyfofashu05.statusos.xposed.ui.StatusBarFont
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * 管理 OriginOS 7 状态栏和锁屏状态栏。
 * 独立控制中心顶部单独布局，其余面板由各自的开关控制。
 */
object SystemUiIosBarHook {

    private const val TAG_CLUSTER = "origin_ios_cluster"
    private const val TAG_QS_HEADER = "origin_ios_qs_header"
    private const val TAG_STOCK_RINGER = "statusos_stock_ringer"
    private const val START_ITEM_GAP_DP = 5.0f

    private const val CLS_PHONE_STATUS_BAR_VIEW = "com.android.systemui.statusbar.phone.PhoneStatusBarView"
    private const val CLS_KEYGUARD_STATUS_BAR_VIEW = "com.vivo.systemui.statusbar.phone.VivoKeyguardStatusBarView"
    private const val CLS_KEYGUARD_CARRIER_LABEL = "com.vivo.systemui.statusbar.network.KeyguardCarrierLabel"
    private const val CLS_SPLIT_QS_STATUS_BAR = "com.vivo.systemui.splitQsStatusBar.VivoSplitQsStatusBarContainer"
    private const val CLS_BASE_QS_STATUS = "com.vivo.systemui.qs.BaseQsStatusContainer"
    private const val CLS_BLOCKABLE_LINEAR_LAYOUT = "com.vivo.systemui.statusbar.phone.BlockableLinearLayout"
    private const val CLS_STATUS_ICON_CONTAINER = "com.android.systemui.statusbar.phone.StatusIconContainer"
    private const val CLS_NOTIFICATION_ICON_CONTAINER = "com.android.systemui.statusbar.phone.NotificationIconContainer"
    private const val CLS_ISLAND_INJECTOR = "com.vivo.systemui.plugin.VivoStatusBarIsLandInjector"
    private const val CLS_STATUS_ISLAND_POLICY = "com.vivo.systemui.statusbar.island.StatusIslandPolicy"
    private const val CLS_CLOCK = "com.android.systemui.statusbar.policy.Clock"
    private const val CLS_VIVO_BATTERY_METER = "com.vivo.systemui.battery.VivoBatteryMeterView"
    private const val CLS_BATTERY_METER = "com.android.systemui.battery.BatteryMeterView"
    private const val CLS_VIVO_HOR_BATTERY = "com.vivo.systemui.battery.VivoHorBatteryIconView"
    private const val CLS_VIVO_VER_BATTERY = "com.vivo.systemui.battery.VivoVerBatteryIconView"
    private const val CLS_VIVO_CIR_BATTERY = "com.vivo.systemui.battery.VivoCirBatteryIconView"

    private val STOCK_KEEP_SLOTS = setOf(
        "bluetooth", "bt", "headset", "hotspot", "rotate", "auto_rotate",
        "volume", "mute", "vibrate", "vibrate_mode", "silent", "ringer", "sound",
        "mute_mode", "volume_mute", "volume_vibrate", "alarm_clock", "alarm",
        "location", "gps", "cast", "nfc", "vpn", "tty", "zen", "dnd",
        "do_not_disturb", "managed_profile", "work_profile"
    )
    private val STOCK_KEEP_KEYWORDS = listOf(
        "vibrate", "silent", "mute", "ringer", "zen", "dnd",
        "bluetooth", "headset", "hotspot", "rotate", "alarm"
    )
    private val STOCK_NETWORK_SLOTS = setOf(
        "wifi", "mobile", "mobile_combo", "data_connection", "signal", "no_sim"
    )

    private val batteryToCluster = WeakHashMap<View, WeakReference<IosNetworkClusterView>>()
    private val containerToCluster = WeakHashMap<View, WeakReference<IosNetworkClusterView>>()
    private val hiddenStockIcons = WeakHashMap<View, Boolean>()
    private val clusterIsTopBar = WeakHashMap<IosNetworkClusterView, Boolean>()
    private val trackedClusters = mutableListOf<WeakReference<IosNetworkClusterView>>()
    private val trackedBars = mutableListOf<WeakReference<ViewGroup>>()
    private val trackedSplitQs = mutableListOf<WeakReference<ViewGroup>>()
    private val trackedClocks = mutableListOf<WeakReference<TextView>>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cachedSbContentsId = 0
    private var cachedSystemIconsId = 0
    private var cachedBatteryId = 0

    @Volatile
    private var currentIslandWidthPx: Float = 0f

    @Volatile
    private var currentIslandAvoidTxPx: Float = 0f

    private val clocksHiddenForIsland = WeakHashMap<TextView, Boolean>()
    private val stockRingerViews = WeakHashMap<ViewGroup, ImageView>()
    private val lastStockRingerSlot = WeakHashMap<ViewGroup, String>()
    private val stockRingerAnimators = WeakHashMap<ViewGroup, Animator>()
    private val trackedEndLayoutListeners = WeakHashMap<View, Boolean>()
    private val trackedQsIconContainers = WeakHashMap<View, Boolean>()
    private val stockSbPadding = WeakHashMap<View, Pair<Int, Int>>()
    private val stockClockPadding = WeakHashMap<TextView, Pair<Int, Int>>()
    private val stockKeyguardCarrierMargin = WeakHashMap<TextView, Int>()
    @Volatile
    private var unlockedStartInsetPx: Int = -1
    @Volatile
    private var unlockedEndInsetPx: Int = -1
    private val trackedKeyguardCarriers = WeakHashMap<TextView, Int>()
    private val keyguardCarrierOverridden = WeakHashMap<TextView, Boolean>()
    private var updatingKeyguardCarrier = false
    @Volatile
    private var installed = false
    private var systemUiClassLoader: ClassLoader? = null

    fun install(classLoader: ClassLoader, config: HookConfig) {
        if (installed) return
        if (XposedHelpers.findClassIfExists(CLS_PHONE_STATUS_BAR_VIEW, classLoader) == null) return
        installed = true
        systemUiClassLoader = classLoader
        IosStatusStateMonitor.onConfigReloaded = {
            refreshAllTrackedViews(config)
        }
        IosStatusStateMonitor.onIndicatorsChanged = {
            synchronized(trackedClocks) {
                trackedClocks.forEach { ref ->
                    ref.get()?.let { clock -> runCatching { XposedHelpers.callMethod(clock, "updateClock") } }
                }
            }
            val containers = synchronized(containerToCluster) {
                containerToCluster.keys.filterIsInstance<ViewGroup>()
            }
            containers.forEach { c ->
                c.post {
                    if (isTargetStatusIconContainer(c, config)) {
                        applyStockIconVisibility(c, config)
                        c.requestLayout()
                    }
                }
            }
            synchronized(trackedBars) {
                trackedBars.removeAll { it.get() == null }
                trackedBars.forEach { ref ->
                    ref.get()?.let { bar ->
                        bar.post { syncStockRingerFromBar(bar, config) }
                    }
                }
            }
        }
        IosStatusStateMonitor.onNetworkStateChanged = { state ->
            syncAllKeyguardCarriers(state, config)
            synchronized(trackedBars) {
                trackedBars.removeAll { it.get() == null }
                trackedBars.forEach { ref -> ref.get()?.let { layoutEndGroup(it, config) } }
            }
        }

        hookBatteryViews(classLoader, config)
        hookStatusIconContainer(classLoader, config)
        hookIslandAvoidance(classLoader, config)
        hookStatusBarContainers(classLoader, config)
        hookKeyguardCarrierLabels(classLoader, config)
        hookSplitQsStatusBar(classLoader, config)
        hookClock(classLoader, config)
        hookNotificationIconContainer(classLoader, config)
    }

    private fun refreshAllTrackedViews(config: HookConfig) {
        val scale = config.getScaleFactor()
        val dualStacked = config.isDualSimStacked()
        val showVolte = config.isShowVolteVonr()
        val showSpeed = config.isShowNetworkSpeed()
        synchronized(trackedBars) {
            trackedBars.removeAll { it.get() == null }
            trackedBars.forEach { ref ->
                val bar = ref.get() ?: return@forEach
                bar.post { applyBarLayout(bar, config) }
            }
        }
        synchronized(trackedClocks) {
            trackedClocks.removeAll { it.get() == null }
            trackedClocks.forEach { ref ->
                val clock = ref.get() ?: return@forEach
                clock.post {
                    styleClockView(clock, config)
                    applyIslandAvoidanceForClock(clock, config)
                }
            }
        }
        synchronized(trackedClusters) {
            trackedClusters.removeAll { it.get() == null }
            trackedClusters.forEach { ref ->
                val cluster = ref.get() ?: return@forEach
                cluster.post {
                    cluster.updateStyle(scale, dualStacked, showVolte, showSpeed)
                }
            }
        }
        synchronized(trackedSplitQs) {
            trackedSplitQs.removeAll { it.get() == null }
            trackedSplitQs.forEach { ref ->
                val qs = ref.get() ?: return@forEach
                qs.post { applySplitQsLayout(qs, config) }
            }
        }
        mainHandler.post {
            syncAllKeyguardCarriers(IosStatusStateMonitor.getCurrentNetworkState(), config)
        }
    }

    private fun isTargetLocation(locationObj: Any?): Boolean {
        val name = locationObj?.toString() ?: return true
        return name == "HOME" || name == "KEYGUARD" || name == "SPLIT_QS" || name == "QS"
    }

    private fun isBatteryTarget(batteryMeterOrIcon: View): Boolean {
        val loc = runCatching { XposedHelpers.getObjectField(batteryMeterOrIcon, "mLocation") }.getOrNull()
        if (loc != null) return isTargetLocation(loc)
        var p = batteryMeterOrIcon.parent
        while (p is View) {
            val cls = p.javaClass.name
            if (cls.contains("MergeQs", ignoreCase = true)) {
                return false
            }
            if (cls == CLS_PHONE_STATUS_BAR_VIEW ||
                cls == CLS_KEYGUARD_STATUS_BAR_VIEW ||
                cls == CLS_SPLIT_QS_STATUS_BAR
            ) {
                return true
            }
            p = p.parent
        }
        return false
    }

    private fun hookBatteryViews(classLoader: ClassLoader, config: HookConfig) {
        // 在目标状态栏采用横向电池布局，兼容系统原先的竖向和圆形设置。
        runCatching {
            val vivoBatteryMeter = XposedHelpers.findClass(CLS_VIVO_BATTERY_METER, classLoader)
            XposedBridge.hookAllMethods(vivoBatteryMeter, "getBatteryStyleMode", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isIosBatteryCapsule()) return
                    val view = param.thisObject as? View ?: return
                    if (isBatteryTarget(view)) {
                        param.result = 1 // 系统横向电池视图 VivoHorBatteryIconView。
                    }
                }
            })

            XposedBridge.hookAllMethods(vivoBatteryMeter, "onDarkChanged", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? View ?: return
                    val intensity = (param.args.getOrNull(1) as? Float) ?: 0f
                    val rawTint = (param.args.getOrNull(2) as? Int) ?: -1
                    val resolvedTint = resolveAreaTint(view, rawTint)
                    synchronized(batteryToCluster) {
                        batteryToCluster[view]?.get()?.updateDarkTint(intensity, resolvedTint)
                    }
                }
            })

            XposedBridge.hookAllMethods(vivoBatteryMeter, "updateColors", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? View ?: return
                    val rawTint = (param.args.getOrNull(2) as? Int) ?: -1
                    val intensity = runCatching { XposedHelpers.getFloatField(view, "mDarkIntensity") }.getOrDefault(0f)
                    val resolvedTint = resolveAreaTint(view, rawTint)
                    synchronized(batteryToCluster) {
                        batteryToCluster[view]?.get()?.updateDarkTint(intensity, resolvedTint)
                    }
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: VivoBatteryMeterView hook failed: $it") }

        // 隐藏外置百分比，并在系统缩放电池图标后重新应用尺寸。
        runCatching {
            val batteryMeter = XposedHelpers.findClass(CLS_BATTERY_METER, classLoader)
            XposedBridge.hookAllMethods(batteryMeter, "updateShowPercent", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isIosBatteryCapsule()) return
                    val view = param.thisObject as? View ?: return
                    if (!isBatteryTarget(view)) return
                    val pctView = runCatching {
                        XposedHelpers.getObjectField(view, "mBatteryPercentView") as? TextView
                    }.getOrNull()
                    if (pctView != null) {
                        pctView.visibility = View.GONE
                    }
                }
            })
            // 系统缩放会叠加状态栏系数和电池保护模式的宽高倍率，需要在缩放完成后恢复测量尺寸。
            XposedBridge.hookAllMethods(batteryMeter, "scaleBatteryMeterViews", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isIosBatteryCapsule()) return
                    val meter = param.thisObject as? View ?: return
                    if (!isBatteryTarget(meter)) return
                    val iconView = runCatching {
                        XposedHelpers.getObjectField(meter, "mBatteryIconView") as? View
                    }.getOrNull() ?: return
                    val density = iconView.resources.displayMetrics.density
                    val scale = config.getScaleFactor()
                    val targetW = batteryWidthPx(iconView, density, scale)
                    val targetH = IosBatteryDrawer.measureHeightPx(density, scale)
                    val lp = (iconView.layoutParams as? LinearLayout.LayoutParams)
                        ?: LinearLayout.LayoutParams(targetW, targetH)
                    if (lp.width != targetW || lp.height != targetH || lp.topMargin != 0 || lp.gravity != Gravity.CENTER_VERTICAL) {
                        lp.width = targetW
                        lp.height = targetH
                        lp.setMargins(0, 0, 0, 0)
                        lp.gravity = Gravity.CENTER_VERTICAL
                        iconView.layoutParams = lp
                    }
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: BatteryMeterView hook failed: $it") }

        // 固定电池视图尺寸，在系统电池基类的子类上绘制动态胶囊。
        val iconClasses = listOf(CLS_VIVO_HOR_BATTERY, CLS_VIVO_VER_BATTERY, CLS_VIVO_CIR_BATTERY)
        for (clsName in iconClasses) {
            runCatching {
                val cls = XposedHelpers.findClass(clsName, classLoader)
                XposedBridge.hookAllMethods(cls, "getBatteryLayoutParams", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isEnabled() || !config.isIosBatteryCapsule()) return
                        val view = param.thisObject as? View ?: return
                        if (!isBatteryTarget(view)) return
                        val density = view.resources.displayMetrics.density
                        val scale = config.getScaleFactor()
                        val lp = LinearLayout.LayoutParams(
                            batteryWidthPx(view, density, scale),
                            IosBatteryDrawer.measureHeightPx(density, scale)
                        )
                        lp.gravity = Gravity.CENTER_VERTICAL
                        param.result = lp
                    }
                })

                XposedBridge.hookAllMethods(cls, "onDraw", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (!config.isEnabled() || !config.isIosBatteryCapsule()) return
                        val view = param.thisObject as? View ?: return
                        if (!isBatteryTarget(view)) return
                        val canvas = param.args.firstOrNull() as? Canvas ?: return
                        IosStatusStateMonitor.registerBatteryView(view)

                        val level = runCatching { XposedHelpers.getIntField(view, "mBatteryLevel") }.getOrDefault(100)
                        val pluggedIn = runCatching { XposedHelpers.getBooleanField(view, "mPluggedIn") }.getOrDefault(false)
                        val charging = runCatching { XposedHelpers.getBooleanField(view, "mCharging") }.getOrDefault(false)
                        val charged = runCatching { XposedHelpers.getBooleanField(view, "mCharged") }.getOrDefault(false)
                        val powerSave = runCatching { XposedHelpers.getBooleanField(view, "mIsPowerSave") }.getOrDefault(false)
                        val darkIntensity = runCatching { XposedHelpers.getFloatField(view, "mDarkIntensity") }.getOrDefault(0f)
                        val rawTint = runCatching { XposedHelpers.getIntField(view, "mIconTint") }.getOrDefault(-1)
                        val iconTint = resolveAreaTint(view, rawTint)

                        val state = IosStatusStateMonitor.resolveBatteryState(
                            BatteryDisplayState(level, pluggedIn, charging, charged, powerSave)
                        )
                        if (isPortraitSplitQsBattery(view)) {
                            IosControlCenterRenderer.draw(
                                canvas, view.width, view.height, view.resources, state,
                                IosStatusStateMonitor.isRotationLocked(),
                                StatusBarFont.get(view.context, 600)
                            )
                            param.result = null
                            return
                        }

                        val wideColorWindow = (view.rootView?.layoutParams as? WindowManager.LayoutParams)
                            ?.colorMode == ActivityInfo.COLOR_MODE_WIDE_COLOR_GAMUT
                        IosBatteryDrawer.draw(
                            canvas = canvas,
                            viewWidth = view.width,
                            viewHeight = view.height,
                            density = view.resources.displayMetrics.density,
                            scale = config.getScaleFactor(),
                            state = state,
                            darkIntensity = darkIntensity,
                            iconTint = iconTint,
                            wideColorWindow = wideColorWindow,
                            typeface = StatusBarFont.get(view.context, 800)
                        )
                        param.result = null
                    }
                })
            }.onFailure { XposedBridge.log("StatusOS: $clsName hook failed: $it") }
        }
    }

    private fun isSplitQsIconContainer(container: View): Boolean {
        val splitLeft = runCatching { XposedHelpers.getBooleanField(container, "mSplitContainerLeft") }.getOrDefault(false)
        val splitRight = runCatching { XposedHelpers.getBooleanField(container, "mSplitContainerRight") }.getOrDefault(false)
        val splitRightExtra = runCatching { XposedHelpers.getBooleanField(container, "mSplitContainerRightExtra") }.getOrDefault(false)
        return container.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE &&
            (splitLeft || splitRight || splitRightExtra)
    }

    private fun isTargetStatusIconContainer(container: View, config: HookConfig): Boolean {
        val mergeRight = runCatching { XposedHelpers.getBooleanField(container, "mMergeContainerRight") }.getOrDefault(false)
        if (mergeRight) return false

        val isTop = runCatching { XposedHelpers.getBooleanField(container, "mIsTopStatusBar") }.getOrDefault(false)
        val isKeyguard = runCatching { XposedHelpers.getBooleanField(container, "mIsKeyguardStatusBar") }.getOrDefault(false)
        return isTop || (isKeyguard && config.isSyncKeyguard()) || isSplitQsIconContainer(container)
    }

    /**
     * Returns true ONLY for stock status icon slots replaced by StatusOS custom components.
     * All other stock icons (Bluetooth, headset, hotspot, auto-rotate, vibrate, silent,
     * alarm, location, cast, NFC, etc.) remain visible with stock behavior.
     */
    private fun shouldHideStockSlot(child: View, config: HookConfig): Boolean {
        val slot = (
            runCatching { XposedHelpers.getObjectField(child, "mSlot") as? String }.getOrNull()
                ?: runCatching { XposedHelpers.callMethod(child, "getSlot") as? String }.getOrNull()
                ?: ""
            ).lowercase()
        val idName = if (child.id != View.NO_ID) {
            runCatching { child.resources.getResourceEntryName(child.id) }.getOrNull()?.lowercase().orEmpty()
        } else {
            ""
        }
        val clsName = child.javaClass.name.lowercase()
        val key = "$slot|$idName|$clsName"

        // Never hide stock bluetooth, headset, hotspot/wifi_ap, rotate, alarm, or DND.
        val isRinger = slot == "mute" || slot == "volume" || slot == "vibrate" ||
            slot == "silent" || slot == "ringer" || slot == "vibrate_mode" ||
            slot == "mute_mode" || slot == "volume_mute" || slot == "volume_vibrate"
        if (isRinger && config.isShowStatusAccessories()) {
            // We render the traced, animated OriginOS vibrate & silent icons directly beside the clock.
            // Collapse the stock mute slot on the right so it never floats in the middle with a gap.
            return true
        }
        if (slot in STOCK_KEEP_SLOTS ||
            STOCK_KEEP_KEYWORDS.any { slot.contains(it) || idName.contains(it) } ||
            slot.contains("wifi_ap") || slot.contains("tether") || idName.contains("hotspot")
        ) {
            return false
        }

        val isWifiCalling = slot.contains("vowifi") || slot.contains("wifi_calling") ||
            idName.contains("vowifi") || clsName.contains("wificalling")

        // Hide stock VoLTE/VoNR/HD/VoWiFi only when our custom VoLTE/VoNR badge is enabled.
        if (config.isShowVolteVonr() && (
                isWifiCalling ||
                    slot.contains("volte") || slot.contains("vonr") ||
                    slot.contains("hd_call") || slot == "hd" || slot.contains("ims_reg") ||
                    idName.contains("volte") || idName.contains("vonr") ||
                    key.contains("volte") || key.contains("vonr")
                )
        ) {
            return true
        }
        // Hide stock network speed only when our custom speed indicator is enabled.
        if (config.isShowNetworkSpeed() && (
                slot.contains("speed") || slot.contains("traffic") ||
                    idName.contains("speed") || idName.contains("traffic") ||
                    clsName.contains("netspeed") || clsName.contains("networkspeed")
                )
        ) {
            return true
        }

        // Always hide stock network / signal / Wi-Fi / airplane icons replaced by IosNetworkClusterView.
        if (isWifiCalling) return false
        if (slot in STOCK_NETWORK_SLOTS ||
            slot == "airplane" ||
            slot.contains("mobile") || slot.contains("signal") || slot.contains("no_sim") ||
            slot.contains("cellular") || slot.contains("data_conn") || slot.contains("network_type") ||
            slot.contains("dual_sim") || slot.contains("sim1") || slot.contains("sim2") ||
            slot.contains("sim_") || slot.contains("roam") || slot.contains("wifi") ||
            idName.contains("mobile") || idName.contains("signal_cluster") || idName.contains("no_sim") ||
            idName.contains("wifi_combo") || idName.contains("wifi_signal") || idName.contains("airplane") ||
            clsName.contains("statusbarmobile") || clsName.contains("statusbarwifi") ||
            clsName.contains("vivomobile") || clsName.contains("vivowifi") ||
            clsName.contains("mobileicon") || clsName.contains("mobileview") ||
            clsName.contains("wifiicon") || clsName.contains("wifiview") ||
            clsName.contains("signalview") || clsName.contains("signalicon") ||
            clsName.contains("modernstatusbar")
        ) {
            return true
        }
        return false
    }

    private fun hideIconChild(child: View, stateTagId: Int, collapse: Boolean = false): Boolean {
        if (stateTagId != 0) {
            val state = child.getTag(stateTagId)
            if (state != null) {
                runCatching {
                    XposedHelpers.setIntField(state, "visibleState", 2)
                    XposedHelpers.setIntField(state, "islandAnimationStatus", 0)
                    XposedHelpers.callMethod(state, "setAlpha", 0f, null)
                }
            }
        }
        child.animate().cancel()
        if (child.alpha != 0f) child.alpha = 0f
        if (collapse && child.visibility != View.GONE) {
            child.visibility = View.GONE
            return true
        }
        return false
    }

    private fun restoreIconChild(child: View, stateTagId: Int): Boolean {
        if (stateTagId != 0) {
            val state = child.getTag(stateTagId)
            if (state != null) {
                runCatching {
                    XposedHelpers.setIntField(state, "visibleState", 0)
                    XposedHelpers.setFloatField(state, "alpha", 1f)
                    XposedHelpers.callMethod(state, "setAlpha", 1f, null)
                    XposedHelpers.callMethod(state, "applyToView", child)
                }
            }
        }
        runCatching {
            XposedHelpers.callMethod(child, "setVisibleState", 0, false)
        }
        var changed = false
        if (child.visibility != View.VISIBLE) {
            child.visibility = View.VISIBLE
            changed = true
        }
        if (child.alpha != 1f) child.alpha = 1f
        return changed
    }

    private fun repackVisibleStockIcons(container: ViewGroup, config: HookConfig) {
        if (!config.isEnabled() || isSplitQsIconContainer(container)) return
        val w = container.width
        if (w <= 0) return
        val d = container.resources.displayMetrics.density
        val gapPx = 2.5f * d
        var cursorRight = (w - container.paddingEnd).toFloat()
        for (i in container.childCount - 1 downTo 0) {
            val child = container.getChildAt(i)
            if (child.visibility != View.VISIBLE || child.alpha <= 0.01f) continue
            if (hiddenStockIcons.containsKey(child)) continue
            val cw = child.width
            if (cw <= 0) continue
            val targetLeft = cursorRight - cw
            val targetTx = targetLeft - child.left
            if (kotlin.math.abs(child.translationX - targetTx) >= 0.5f) {
                child.translationX = targetTx
            }
            cursorRight = targetLeft - gapPx
        }
    }

    private fun ensureStockRingerView(bar: ViewGroup): ImageView? {
        synchronized(stockRingerViews) {
            stockRingerViews[bar]?.let { return it }
        }
        val res = bar.resources
        val pkg = bar.context.packageName
        val capsuleId = res.getIdentifier("status_bar_start_side_except_capsule", "id", pkg)
        val clockId = res.getIdentifier("clock", "id", pkg)
        val capsule = (if (capsuleId != 0) bar.findViewById<LinearLayout>(capsuleId) else null) ?: return null
        capsule.findViewWithTag<ImageView>(TAG_STOCK_RINGER)?.let { existing ->
            synchronized(stockRingerViews) { stockRingerViews[bar] = existing }
            return existing
        }
        val clock = if (clockId != 0) capsule.findViewById<View>(clockId) else null
        val insertIdx = if (clock != null) (capsule.indexOfChild(clock) + 1).coerceAtMost(capsule.childCount) else 1
        val d = res.displayMetrics.density
        val sizePx = (14f * d).roundToInt()
        val gapPx = (START_ITEM_GAP_DP * d).roundToInt()
        val iv = ImageView(bar.context).apply {
            tag = TAG_STOCK_RINGER
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val lp = LinearLayout.LayoutParams(sizePx, sizePx).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginStart = gapPx
            marginEnd = 0
        }
        capsule.addView(iv, insertIdx, lp)
        synchronized(stockRingerViews) { stockRingerViews[bar] = iv }
        return iv
    }

    private fun applyUniformStartSideSpacing(bar: ViewGroup, gapPx: Int) {
        val res = bar.resources
        val pkg = bar.context.packageName
        val clockId = res.getIdentifier("clock", "id", pkg)
        val notifAreaId = res.getIdentifier("notification_icon_area", "id", pkg)
        val notifIconsId = res.getIdentifier("notificationIcons", "id", pkg)
        val clock = if (clockId != 0) bar.findViewById<TextView>(clockId) else null
        if (clock != null) {
            val stockPad = rememberStockClockPadding(clock)
            if (clock.paddingStart != stockPad.first || clock.paddingEnd != 0) {
                clock.setPaddingRelative(stockPad.first, clock.paddingTop, 0, clock.paddingBottom)
            }
            val clp = clock.layoutParams
            if (clp != null && clp.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
                clp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                clock.layoutParams = clp
            }
            if (clp is ViewGroup.MarginLayoutParams && clp.marginEnd != 0) {
                clp.marginEnd = 0
                clock.layoutParams = clp
            }
        }
        val notifArea = if (notifAreaId != 0) bar.findViewById<View>(notifAreaId) else null
        if (notifArea != null) {
            if (notifArea.paddingStart != 0) {
                notifArea.setPaddingRelative(0, notifArea.paddingTop, notifArea.paddingEnd, notifArea.paddingBottom)
            }
            (notifArea.layoutParams as? ViewGroup.MarginLayoutParams)?.let { mlp ->
                if (mlp.marginStart != gapPx) {
                    mlp.marginStart = gapPx
                    notifArea.layoutParams = mlp
                }
            }
        }
        val notifIcons = if (notifIconsId != 0) bar.findViewById<View>(notifIconsId) else null
        if (notifIcons != null && notifIcons.paddingStart != 0) {
            notifIcons.setPaddingRelative(0, notifIcons.paddingTop, notifIcons.paddingEnd, notifIcons.paddingBottom)
        }
    }

    private fun isStockIconSlotVisible(child: View): Boolean {
        val iconObj = runCatching { XposedHelpers.getObjectField(child, "mIcon") }.getOrNull() ?: return false
        return runCatching { XposedHelpers.getBooleanField(iconObj, "visible") }.getOrDefault(false)
    }

    private fun readStockSlotName(child: View): String = (
        runCatching { XposedHelpers.getObjectField(child, "mSlot") as? String }.getOrNull()
            ?: runCatching { XposedHelpers.callMethod(child, "getSlot") as? String }.getOrNull()
            ?: ""
        ).lowercase()

    private fun resolveStockIconDrawable(child: View): Drawable? {
        val iconObj = runCatching { XposedHelpers.getObjectField(child, "mIcon") }.getOrNull()
        val icon = if (iconObj != null) {
            runCatching { XposedHelpers.getObjectField(iconObj, "icon") as? Icon }.getOrNull()
        } else {
            null
        }
        val fromIcon = icon?.let { runCatching { it.loadDrawable(child.context)?.mutate() }.getOrNull() }
        if (fromIcon != null) return fromIcon
        val direct = (child as? ImageView)?.drawable ?: return null
        return direct.constantState?.newDrawable(child.resources)?.mutate() ?: direct
    }

    private fun animateStockRingerShow(bar: ViewGroup, iv: ImageView, sizePx: Int, gapPx: Int) {
        stockRingerAnimators.remove(bar)?.cancel()
        iv.animate().cancel()
        iv.rotation = 0f
        iv.translationX = 0f
        val lp = iv.layoutParams as? LinearLayout.LayoutParams
        val wasGone = iv.visibility != View.VISIBLE
        if (wasGone) {
            iv.visibility = View.VISIBLE
            iv.alpha = 0f
            iv.scaleX = 0.84f
            iv.scaleY = 0.84f
            if (lp != null) {
                lp.width = 0
                lp.height = sizePx
                lp.marginStart = 0
                lp.marginEnd = 0
                iv.layoutParams = lp
            }
            val animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 180L
                interpolator = DecelerateInterpolator()
                addUpdateListener { va ->
                    val f = (va.animatedValue as? Float) ?: 1f
                    iv.alpha = f
                    val scale = 0.84f + 0.16f * f
                    iv.scaleX = scale
                    iv.scaleY = scale
                    if (lp != null) {
                        lp.width = (sizePx * f).roundToInt()
                        lp.height = sizePx
                        lp.marginStart = (gapPx * f).roundToInt()
                        lp.marginEnd = 0
                        iv.layoutParams = lp
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        iv.alpha = 1f
                        iv.scaleX = 1f
                        iv.scaleY = 1f
                        if (lp != null) {
                            lp.width = sizePx
                            lp.height = sizePx
                            lp.marginStart = gapPx
                            lp.marginEnd = 0
                            iv.layoutParams = lp
                        }
                        (iv.parent as? View)?.requestLayout()
                    }
                })
            }
            stockRingerAnimators[bar] = animator
            animator.start()
        } else {
            if (lp != null && (lp.width != sizePx || lp.height != sizePx || lp.marginStart != gapPx || lp.marginEnd != 0)) {
                lp.width = sizePx
                lp.height = sizePx
                lp.marginStart = gapPx
                lp.marginEnd = 0
                iv.layoutParams = lp
            }
            iv.alpha = 0.45f
            iv.scaleX = 0.90f
            iv.scaleY = 0.90f
            iv.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .setInterpolator(DecelerateInterpolator())
                .start()
        }
        (iv.parent as? View)?.requestLayout()
    }

    private fun animateStockRingerHide(bar: ViewGroup, iv: ImageView) {
        stockRingerAnimators.remove(bar)?.cancel()
        iv.animate().cancel()
        if (iv.visibility != View.VISIBLE) {
            iv.visibility = View.GONE
            (iv.parent as? View)?.requestLayout()
            return
        }
        val lp = iv.layoutParams as? LinearLayout.LayoutParams
        val startW = (lp?.width ?: iv.width).coerceAtLeast(0)
        val startMargin = (lp?.marginStart ?: 0).coerceAtLeast(0)
        val animator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { va ->
                val f = (va.animatedValue as? Float) ?: 0f
                iv.alpha = f
                val scale = 0.84f + 0.16f * f
                iv.scaleX = scale
                iv.scaleY = scale
                if (lp != null) {
                    lp.width = (startW * f).roundToInt()
                    lp.marginStart = (startMargin * f).roundToInt()
                    lp.marginEnd = 0
                    iv.layoutParams = lp
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    iv.visibility = View.GONE
                    iv.alpha = 1f
                    iv.scaleX = 1f
                    iv.scaleY = 1f
                    iv.rotation = 0f
                    iv.translationX = 0f
                    if (lp != null) {
                        val gapPx = (START_ITEM_GAP_DP * bar.resources.displayMetrics.density).roundToInt()
                        lp.width = startW
                        lp.marginStart = gapPx
                        lp.marginEnd = 0
                        iv.layoutParams = lp
                    }
                    (iv.parent as? View)?.requestLayout()
                }
            })
        }
        stockRingerAnimators[bar] = animator
        animator.start()
    }

    private fun syncStockRingerFromBar(bar: ViewGroup, config: HookConfig) {
        if (bar.javaClass.name != CLS_PHONE_STATUS_BAR_VIEW) return
        val iv = ensureStockRingerView(bar) ?: return
        val d = bar.resources.displayMetrics.density
        val gapPx = (START_ITEM_GAP_DP * d * config.getScaleFactor()).roundToInt()
        applyUniformStartSideSpacing(bar, gapPx)

        if (!config.isEnabled() || !config.isShowStatusAccessories()) {
            lastStockRingerSlot.remove(bar)
            stockRingerAnimators.remove(bar)?.cancel()
            iv.animate().cancel()
            if (iv.visibility != View.GONE) {
                iv.visibility = View.GONE
                (iv.parent as? View)?.requestLayout()
            }
            return
        }
        val res = bar.resources
        val pkg = bar.context.packageName
        val statusIconsId = res.getIdentifier("statusIcons", "id", pkg)
        val statusIcons = (if (statusIconsId != 0) bar.findViewById<ViewGroup>(statusIconsId) else null) ?: return

        var muteView: View? = null
        var volumeView: View? = null
        for (i in 0 until statusIcons.childCount) {
            val child = statusIcons.getChildAt(i)
            when (readStockSlotName(child)) {
                "mute" -> if (isStockIconSlotVisible(child)) muteView = child
                "volume" -> if (isStockIconSlotVisible(child)) volumeView = child
            }
        }
        val sourceSlot = when {
            muteView != null -> "mute"
            volumeView != null -> "volume"
            else -> ""
        }
        val source = muteView ?: volumeView
        val prevSlot = lastStockRingerSlot[bar].orEmpty()

        if (source == null) {
            if (prevSlot.isNotEmpty() || iv.visibility == View.VISIBLE) {
                lastStockRingerSlot[bar] = ""
                animateStockRingerHide(bar, iv)
            }
            return
        }
        val clockId = res.getIdentifier("clock", "id", pkg)
        val clock = if (clockId != 0) bar.findViewById<TextView>(clockId) else null
        val fgColor = clock?.currentTextColor ?: Color.WHITE
        val sizePx = (14f * d * config.getScaleFactor()).roundToInt()

        if (sourceSlot != prevSlot || iv.visibility != View.VISIBLE) {
            val drawable = resolveStockIconDrawable(source)
            if (drawable == null) {
                if (prevSlot.isNotEmpty() || iv.visibility == View.VISIBLE) {
                    lastStockRingerSlot[bar] = ""
                    animateStockRingerHide(bar, iv)
                }
                return
            }
            drawable.setTint(fgColor)
            iv.setImageDrawable(drawable)
            lastStockRingerSlot[bar] = sourceSlot
            (drawable as? Animatable)?.start()
            animateStockRingerShow(bar, iv, sizePx, gapPx)
        } else {
            iv.drawable?.setTint(fgColor)
            if (stockRingerAnimators[bar]?.isRunning != true) {
                (iv.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    if (lp.width != sizePx || lp.height != sizePx || lp.marginStart != gapPx || lp.marginEnd != 0) {
                        lp.width = sizePx
                        lp.height = sizePx
                        lp.marginStart = gapPx
                        lp.marginEnd = 0
                        iv.layoutParams = lp
                    }
                }
            }
        }
    }

    private fun applyStockIconVisibility(container: ViewGroup, config: HookConfig) {
        val res = container.resources
        val stateTagId = res.getIdentifier("status_bar_view_state_tag", "id", container.context.packageName)

        if (!config.isEnabled()) {
            container.alpha = 1f
            var changed = false
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                if (hiddenStockIcons.remove(child) != null) {
                    if (restoreIconChild(child, stateTagId)) changed = true
                }
            }
            if (changed) container.requestLayout()
        } else if (isSplitQsIconContainer(container)) {
            container.alpha = 0f
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                hiddenStockIcons[child] = true
                hideIconChild(child, stateTagId, collapse = false)
            }
        } else {
            // Keep all non-replaced stock icons (BT, headset, hotspot, rotate, alarm, etc.) cleanly on the right.
            // Replaced icons (network/wifi/airplane/volte/speed/mute/volume) collapse with View.GONE so zero gap remains.
            container.alpha = 1f
            var changed = false
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                if (shouldHideStockSlot(child, config)) {
                    hiddenStockIcons[child] = true
                    if (hideIconChild(child, stateTagId, collapse = true)) changed = true
                } else if (hiddenStockIcons.remove(child) != null) {
                    if (restoreIconChild(child, stateTagId)) changed = true
                }
            }
            repackVisibleStockIcons(container, config)
            if (changed) container.requestLayout()
        }

        // Mirror active stock mute/volume drawable straight beside the clock.
        if (!isSplitQsIconContainer(container)) {
            var p: Any? = container
            while (p is ViewGroup) {
                if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW) {
                    syncStockRingerFromBar(p, config)
                    break
                }
                p = p.parent
            }
        }
    }

    private fun hookStatusIconContainer(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val blockableCls = XposedHelpers.findClass(CLS_BLOCKABLE_LINEAR_LAYOUT, classLoader)
            XposedBridge.hookAllMethods(blockableCls, "shouldShowByPolicy", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled()) return
                    val container = param.thisObject as? View ?: return
                    // Suppress ONLY the portrait split Control Center icon containers so stock icons
                    // never flash/distort over our custom header while sliding down.
                    if (isSplitQsIconContainer(container)) {
                        param.result = false
                    }
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: BlockableLinearLayout hook failed: $it") }

        runCatching {
            val cls = XposedHelpers.findClass(CLS_STATUS_ICON_CONTAINER, classLoader)
            XposedBridge.hookAllMethods(cls, "calculateIconTranslations", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val container = param.thisObject as? ViewGroup ?: return
                    if (!isTargetStatusIconContainer(container, config)) return

                    applyStockIconVisibility(container, config)
                    if (config.isEnabled() && isSplitQsIconContainer(container)) return

                    val cluster = synchronized(containerToCluster) { containerToCluster[container]?.get() } ?: return
                    var p = cluster.parent
                    while (p is ViewGroup) {
                        if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW || p.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW) {
                            layoutEndGroup(p, config)
                            break
                        }
                        p = p.parent
                    }
                }
            })

            XposedBridge.hookAllMethods(cls, "onLayout", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val container = param.thisObject as? ViewGroup ?: return
                    if (!isTargetStatusIconContainer(container, config)) return
                    applyStockIconVisibility(container, config)
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: StatusIconContainer hook failed: $it") }
    }

    private fun hookIslandAvoidance(classLoader: ClassLoader, config: HookConfig) {
        val dispatchAvoidance: (Float, Float) -> Unit = { widthPx, avoidTxPx ->
            if (currentIslandWidthPx != widthPx || currentIslandAvoidTxPx != avoidTxPx) {
                currentIslandWidthPx = widthPx
                currentIslandAvoidTxPx = avoidTxPx
                mainHandler.post { applyIslandAvoidanceAll(config) }
            }
        }

        runCatching {
            val injectorCls = XposedHelpers.findClass(CLS_ISLAND_INJECTOR, classLoader)
            XposedBridge.hookAllMethods(injectorCls, "doIslandAvoid", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val injector = param.thisObject ?: return
                    val islandW = runCatching { XposedHelpers.getFloatField(injector, "mIslandWidth") }.getOrDefault(0f)
                    val transW = runCatching { XposedHelpers.getFloatField(injector, "mTransIslandWidth") }.getOrDefault(0f)
                    val avoidTx = runCatching { XposedHelpers.getFloatField(injector, "mIslandTranslationX") }.getOrDefault(0f)
                    dispatchAvoidance(maxOf(islandW, transW), avoidTx)
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: VivoStatusBarIsLandInjector hook failed: $it") }

        runCatching {
            val policyCls = XposedHelpers.findClass(CLS_STATUS_ISLAND_POLICY, classLoader)
            XposedBridge.hookAllMethods(policyCls, "onIslandWidthChangedListener", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val w = (param.args.getOrNull(0) as? Float) ?: return
                    val tx = (param.args.getOrNull(1) as? Float) ?: 0f
                    dispatchAvoidance(w, tx)
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: StatusIslandPolicy hook failed: $it") }

        runCatching {
            val blockableCls = XposedHelpers.findClass(CLS_BLOCKABLE_LINEAR_LAYOUT, classLoader)
            XposedBridge.hookAllMethods(blockableCls, "onIslandWidthChangedListener", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? View ?: return
                    if (!isTargetStatusIconContainer(view, config)) return
                    val w = (param.args.getOrNull(0) as? Float) ?: return
                    val tx = (param.args.getOrNull(1) as? Float) ?: 0f
                    dispatchAvoidance(w, tx)
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: BlockableLinearLayout island hook failed: $it") }
    }

    private fun applyIslandAvoidanceAll(config: HookConfig) {
        synchronized(trackedBars) {
            trackedBars.removeAll { it.get() == null }
            trackedBars.forEach { ref -> ref.get()?.let { layoutEndGroup(it, config) } }
        }
        synchronized(trackedClocks) {
            trackedClocks.removeAll { it.get() == null }
            trackedClocks.forEach { ref ->
                ref.get()?.let { applyIslandAvoidanceForClock(it, config) }
            }
        }
    }

    private fun applyIslandAvoidanceForClock(clock: TextView, config: HookConfig) {
        if (!config.isEnabled() || !config.isIosClockLayout() || !config.isHideNotificationIcons()) {
            clock.translationX = 0f
            setClockHiddenForIsland(clock, false)
            return
        }
        if (currentIslandWidthPx <= 0f) {
            clock.translationX = 0f
            setClockHiddenForIsland(clock, false)
            return
        }
        val stockLeftPx = stockStartPaddingPx(clock).toFloat()
        val ears = earsPx(clock, withIsland = true)
        val textW = Layout.getDesiredWidth(clock.text ?: "", clock.paint)
        val restingLeft = clockRestingLeftInBarPx(clock).toFloat()
        val maxRight = ears[1]
        // Shift left only if an expanding island reaches the clock; fade out if it still cannot fit.
        val overflow = (restingLeft + textW) - maxRight
        val minTx = (stockLeftPx - restingLeft).coerceAtMost(0f)
        clock.translationX = if (overflow > 0f) (-overflow).coerceAtLeast(minTx) else 0f
        setClockHiddenForIsland(clock, textW > maxRight - minOf(stockLeftPx, restingLeft))
    }

    /**
     * 原子岛过宽、时钟移到最左端也放不下时才隐藏。
     * 恢复时只处理由模块隐藏的时钟，保留系统自身的可见性控制。
     */
    private fun setClockHiddenForIsland(clock: TextView, hide: Boolean) {
        if (hide) {
            clocksHiddenForIsland[clock] = true
            clock.alpha = 0f
        } else if (clocksHiddenForIsland.remove(clock) != null) {
            clock.alpha = 1f
        }
    }

    private fun hookStatusBarContainers(classLoader: ClassLoader, config: HookConfig) {
        val attachHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val bar = param.thisObject as? ViewGroup ?: return
                IosStatusStateMonitor.ensureStarted(bar.context, config, systemUiClassLoader)
                synchronized(trackedBars) {
                    if (trackedBars.none { it.get() === bar }) {
                        trackedBars.add(WeakReference(bar))
                    }
                }
                applyBarLayout(bar, config)
            }
        }

        listOf(CLS_PHONE_STATUS_BAR_VIEW, CLS_KEYGUARD_STATUS_BAR_VIEW).forEach { clsName ->
            runCatching {
                val cls = XposedHelpers.findClass(clsName, classLoader)
                XposedBridge.hookAllMethods(cls, "onFinishInflate", attachHook)
                XposedBridge.hookAllMethods(cls, "onAttachedToWindow", attachHook)
                XposedBridge.hookAllMethods(cls, "updateLayoutForCutout", attachHook)
            }.onFailure { XposedBridge.log("StatusOS: $clsName hook failed: $it") }
        }
    }

    private fun hookKeyguardCarrierLabels(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val cls = XposedHelpers.findClass(CLS_KEYGUARD_CARRIER_LABEL, classLoader)
            XposedBridge.hookAllMethods(cls, "setVisibility", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isSyncKeyguard()) return
                    val label = param.thisObject as? TextView ?: return
                    val slot = synchronized(trackedKeyguardCarriers) { trackedKeyguardCarriers[label] }
                        ?: runCatching { XposedHelpers.getIntField(label, "mSlot") }.getOrNull()
                        ?: return
                    val sim = IosStatusStateMonitor.getCurrentNetworkState().sims.firstOrNull { it.slotIndex == slot }
                    if (IosStatusRules.resolveKeyguardWifiCallingText(sim) != null) {
                        val requested = (param.args.firstOrNull() as? Int) ?: return
                        if (requested != View.VISIBLE) {
                            param.args[0] = View.VISIBLE
                        }
                    }
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: KeyguardCarrierLabel hook failed: $it") }
    }

    private fun trackKeyguardCarrierLabel(label: TextView, slotIndex: Int, config: HookConfig) {
        val newlyTracked = synchronized(trackedKeyguardCarriers) {
            trackedKeyguardCarriers.put(label, slotIndex) == null
        }
        if (newlyTracked) {
            label.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (updatingKeyguardCarrier) return
                    syncKeyguardCarrierLabel(label, slotIndex, IosStatusStateMonitor.getCurrentNetworkState(), config)
                }
            })
        }
        syncKeyguardCarrierLabel(label, slotIndex, IosStatusStateMonitor.getCurrentNetworkState(), config)
    }

    private fun syncAllKeyguardCarriers(state: NetworkDisplayState, config: HookConfig) {
        val snapshot = synchronized(trackedKeyguardCarriers) {
            trackedKeyguardCarriers.entries.map { it.key to it.value }
        }
        snapshot.forEach { (label, slotIndex) ->
            syncKeyguardCarrierLabel(label, slotIndex, state, config)
        }
    }

    private fun syncKeyguardCarrierLabel(
        label: TextView,
        slotIndex: Int,
        state: NetworkDisplayState,
        config: HookConfig
    ) {
        val active = config.isEnabled() && config.isSyncKeyguard()
        val sim = if (active) state.sims.firstOrNull { it.slotIndex == slotIndex } else null
        val wfcText = IosStatusRules.resolveKeyguardWifiCallingText(sim)
        if (wfcText != null) {
            keyguardCarrierOverridden[label] = true
            if (label.visibility != View.VISIBLE) {
                label.visibility = View.VISIBLE
            }
            if (label.text?.toString() != wfcText) {
                updatingKeyguardCarrier = true
                try {
                    label.text = wfcText
                } finally {
                    updatingKeyguardCarrier = false
                }
            }
        } else if (keyguardCarrierOverridden.remove(label) == true) {
            runCatching { XposedHelpers.callMethod(label, "updateNetworkName", false) }
        }
    }

    private fun hookSplitQsStatusBar(classLoader: ClassLoader, config: HookConfig) {
        val qsHook = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val qs = param.thisObject as? ViewGroup ?: return
                if (qs.javaClass.name != CLS_SPLIT_QS_STATUS_BAR) return
                IosStatusStateMonitor.ensureStarted(qs.context, config, systemUiClassLoader)
                synchronized(trackedSplitQs) {
                    if (trackedSplitQs.none { it.get() === qs }) {
                        trackedSplitQs.add(WeakReference(qs))
                    }
                }
                applySplitQsLayout(qs, config)
            }
        }

        runCatching {
            val splitCls = XposedHelpers.findClass(CLS_SPLIT_QS_STATUS_BAR, classLoader)
            XposedBridge.hookAllMethods(splitCls, "onFinishInflate", qsHook)
            XposedBridge.hookAllMethods(splitCls, "onAttachedToWindow", qsHook)
            XposedBridge.hookAllMethods(splitCls, "updateMobileViewsLayout", qsHook)
            XposedBridge.hookAllMethods(splitCls, "updateLayoutForOrientationChanged", qsHook)
            XposedBridge.hookAllMethods(splitCls, "onLayout", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val qs = param.thisObject as? ViewGroup ?: return
                    if (qs.javaClass.name != CLS_SPLIT_QS_STATUS_BAR) return
                    val isLandscape = runCatching { XposedHelpers.getBooleanField(qs, "mIsLandscape") }.getOrDefault(false)
                    if (!config.isEnabled() || isLandscape) return
                    // Guard against stock icon flash mid-pull-down without triggering requestLayout().
                    for (field in listOf("mMobileGroup1", "mMobileGroup2", "mMobileGroup3", "leftStatusIconContainer", "rightStatusIconContainer", "rightExtraStatusIconContainer")) {
                        val v = runCatching { XposedHelpers.getObjectField(qs, field) as? View }.getOrNull() ?: continue
                        if (v.visibility != View.GONE) v.visibility = View.GONE
                        if (v.alpha != 0f) v.alpha = 0f
                    }
                    runCatching { XposedHelpers.getObjectField(qs, "mFirstLineNetwork") as? ViewGroup }
                        .getOrNull()
                        ?.findViewWithTag<IosControlCenterHeaderView>(TAG_QS_HEADER)
                        ?.syncHorizontalOffset()
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: VivoSplitQsStatusBarContainer hook failed: $it") }

        runCatching {
            val baseCls = XposedHelpers.findClass(CLS_BASE_QS_STATUS, classLoader)
            XposedBridge.hookAllMethods(baseCls, "updateMobileGroupLocation", qsHook)
        }.onFailure { XposedBridge.log("StatusOS: BaseQsStatusContainer hook failed: $it") }
    }

    private fun applySplitQsLayout(qs: ViewGroup, config: HookConfig) {
        val ctx = qs.context
        val enabled = config.isEnabled()
        val isLandscape = runCatching { XposedHelpers.getBooleanField(qs, "mIsLandscape") }.getOrDefault(false)

        val firstLineNetwork = runCatching { XposedHelpers.getObjectField(qs, "mFirstLineNetwork") as? LinearLayout }.getOrNull()
        val secondLineNetwork = runCatching { XposedHelpers.getObjectField(qs, "mSecondLineNetwork") as? LinearLayout }.getOrNull()
        val extraSystemIconArea = runCatching { XposedHelpers.getObjectField(qs, "mExtraSystemIconArea") as? LinearLayout }.getOrNull()
        val rightExcludeBattery = runCatching { XposedHelpers.getObjectField(qs, "mRightSystemIconsExcludeBattery") as? LinearLayout }.getOrNull()
        val batteryMeter = runCatching { XposedHelpers.getObjectField(qs, "mBatteryMeterView") as? View }.getOrNull()
        val leftIcons = runCatching { XposedHelpers.getObjectField(qs, "leftStatusIconContainer") as? View }.getOrNull()
        val rightIcons = runCatching { XposedHelpers.getObjectField(qs, "rightStatusIconContainer") as? View }.getOrNull()
        val rightExtraIcons = runCatching { XposedHelpers.getObjectField(qs, "rightExtraStatusIconContainer") as? View }.getOrNull()
        val mobile1 = runCatching { XposedHelpers.getObjectField(qs, "mMobileGroup1") as? View }.getOrNull()
        val mobile2 = runCatching { XposedHelpers.getObjectField(qs, "mMobileGroup2") as? View }.getOrNull()
        val mobile3 = runCatching { XposedHelpers.getObjectField(qs, "mMobileGroup3") as? View }.getOrNull()

        // 双行控制中心顶部仅适用于竖屏。横屏或关闭功能时恢复系统布局。
        if (!enabled || isLandscape) {
            firstLineNetwork?.findViewWithTag<View>(TAG_QS_HEADER)?.let { header ->
                header.visibility = View.GONE
                header.translationX = 0f
            }
            listOfNotNull(mobile1, mobile2, mobile3, leftIcons, rightIcons, rightExtraIcons, secondLineNetwork, extraSystemIconArea)
                .forEach { v ->
                    v.visibility = View.VISIBLE
                    v.alpha = 1f
                }
            return
        }

        // 竖屏时信号和 Wi-Fi 在左侧双卡区域，旋转锁、百分比和电池在右侧。
        listOfNotNull(mobile1, mobile2, mobile3).forEach { it.visibility = View.GONE }
        listOfNotNull(leftIcons, rightIcons, rightExtraIcons).forEach {
            it.visibility = View.GONE
            it.alpha = 0f
        }
        // 保持第二行容器可见，避免隐私提示的布局锚点移动。
        secondLineNetwork?.visibility = View.INVISIBLE
        extraSystemIconArea?.visibility = View.INVISIBLE

        if (batteryMeter != null) {
            runCatching {
                (XposedHelpers.getObjectField(batteryMeter, "mBatteryPercentView") as? TextView)?.visibility = View.GONE
            }
        }

        if (firstLineNetwork != null) {
            var header = firstLineNetwork.findViewWithTag<IosControlCenterHeaderView>(TAG_QS_HEADER)
            firstLineNetwork.visibility = View.VISIBLE
            firstLineNetwork.alpha = 1f
            if (header == null) {
                header = IosControlCenterHeaderView(ctx).apply { tag = TAG_QS_HEADER }
                firstLineNetwork.addView(
                    header,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
                )
            }
            header.visibility = View.VISIBLE
            // 将第二张卡绘制在首行与隐私提示之间的原生留白中。
            var p: Any? = firstLineNetwork
            while (p is ViewGroup) {
                p.clipChildren = false
                if (p === qs) break
                p = p.parent
            }
            header.syncHorizontalOffset()
            // 图标容器每次重新布局都校正水平位置，尤其是横屏切回竖屏时。
            val iconContainer = runCatching { XposedHelpers.getObjectField(qs, "mIconContainer") as? View }.getOrNull()
            if (iconContainer != null && trackedQsIconContainers.put(iconContainer, true) == null) {
                iconContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    firstLineNetwork.findViewWithTag<IosControlCenterHeaderView>(TAG_QS_HEADER)
                        ?.takeIf { it.visibility == View.VISIBLE }
                        ?.syncHorizontalOffset()
                }
            }
            IosStatusStateMonitor.registerNetworkView(header)
        }
    }

    private fun applyBarLayout(bar: ViewGroup, config: HookConfig) {
        val ctx = bar.context
        val pkg = ctx.packageName
        val res = bar.resources
        val isKeyguard = bar.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW

        if (isKeyguard && !config.isSyncKeyguard()) return
        val enabled = config.isEnabled()

        // 将网络图标组插入 system_icons 容器的电池前方，并在刷新时更新。
        val systemIconsId = res.getIdentifier("system_icons", "id", pkg)
        val batteryId = res.getIdentifier("battery", "id", pkg)
        val statusIconsId = res.getIdentifier("statusIcons", "id", pkg)

        val systemIcons = if (systemIconsId != 0) bar.findViewById<LinearLayout>(systemIconsId) else null
        val batteryView = if (batteryId != 0) bar.findViewById<View>(batteryId) else null
        val statusIcons = if (statusIconsId != 0) bar.findViewById<View>(statusIconsId) else null

        if (systemIcons != null && batteryView != null) {
            var cluster = systemIcons.findViewWithTag<IosNetworkClusterView>(TAG_CLUSTER)
            if (enabled) {
                if (cluster == null) {
                    cluster = IosNetworkClusterView(ctx).apply {
                        tag = TAG_CLUSTER
                    }
                    val batIndex = systemIcons.indexOfChild(batteryView).coerceAtLeast(0)
                    val lp = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    ).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        marginEnd = 0
                    }
                    systemIcons.addView(cluster, batIndex, lp)
                } else {
                    (cluster.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                        val wantMargin = 0
                        if (lp.marginEnd != wantMargin) {
                            lp.marginEnd = wantMargin
                            cluster.layoutParams = lp
                        }
                    }
                    cluster.visibility = View.VISIBLE
                }

                synchronized(clusterIsTopBar) {
                    clusterIsTopBar[cluster] = true
                }
                cluster.updateStyle(
                    scaleFactor = config.getScaleFactor(),
                    dualSimStackedEnabled = config.isDualSimStacked(),
                    volteVonrEnabled = config.isShowVolteVonr(),
                    networkSpeedEnabled = config.isShowNetworkSpeed()
                )
                cluster.onLayoutBoundsChanged = {
                    layoutEndGroup(bar, config)
                }
                synchronized(trackedClusters) {
                    if (trackedClusters.none { it.get() === cluster }) {
                        trackedClusters.add(WeakReference(cluster))
                    }
                }
                IosStatusStateMonitor.registerNetworkView(cluster)

                val intensity = runCatching { XposedHelpers.getFloatField(batteryView, "mDarkIntensity") }.getOrDefault(0f)
                val rawTint = runCatching { XposedHelpers.getIntField(batteryView, "mIconTint") }.getOrDefault(-1)
                cluster.updateDarkTint(intensity, resolveAreaTint(batteryView, rawTint))

                synchronized(batteryToCluster) {
                    batteryToCluster[batteryView] = WeakReference(cluster)
                }
                if (statusIcons != null) {
                    synchronized(containerToCluster) {
                        containerToCluster[statusIcons] = WeakReference(cluster)
                    }
                    if (statusIcons.paddingEnd != 0) {
                        statusIcons.setPaddingRelative(
                            statusIcons.paddingStart,
                            statusIcons.paddingTop,
                            0,
                            statusIcons.paddingBottom
                        )
                    }
                    (statusIcons.layoutParams as? ViewGroup.MarginLayoutParams)?.let { mlp ->
                        if (mlp.marginEnd != 0) {
                            mlp.marginEnd = 0
                            statusIcons.layoutParams = mlp
                        }
                    }
                    if (statusIcons is ViewGroup) {
                        applyStockIconVisibility(statusIcons, config)
                    } else {
                        statusIcons.alpha = 1f
                    }
                    statusIcons.requestLayout()
                }
                val stateTagId = res.getIdentifier("status_bar_view_state_tag", "id", pkg)
                for (i in 0 until systemIcons.childCount) {
                    val sib = systemIcons.getChildAt(i)
                    if (sib === statusIcons || sib === batteryView || sib === cluster) continue
                    if (shouldHideStockSlot(sib, config)) {
                        hiddenStockIcons[sib] = true
                        hideIconChild(sib, stateTagId, collapse = true)
                    } else if (hiddenStockIcons.remove(sib) != null) {
                        restoreIconChild(sib, stateTagId)
                    }
                }
            } else {
                cluster?.visibility = View.GONE
                cluster?.translationX = 0f
                batteryView.translationX = 0f
                statusIcons?.alpha = 1f
                if (statusIcons is ViewGroup) {
                    applyStockIconVisibility(statusIcons, config)
                }
                val stateTagId = res.getIdentifier("status_bar_view_state_tag", "id", pkg)
                for (i in 0 until systemIcons.childCount) {
                    val sib = systemIcons.getChildAt(i)
                    if (hiddenStockIcons.remove(sib) != null) {
                        restoreIconChild(sib, stateTagId)
                    }
                }
            }
        }

        // Preserve stock status_bar_contents padding on unlocked bar, and mirror those exact
        // effective insets onto the lockscreen bar so both match pixel-for-pixel.
        val sbContentsId = resolveSbContentsId(res, pkg)
        val sbContents = if (sbContentsId != 0) bar.findViewById<View>(sbContentsId) else null
        if (sbContents != null) {
            val stockPad = rememberStockSbPadding(sbContents)
            if (enabled) {
                if (!isKeyguard) {
                    captureUnlockedInsets(bar, sbContents, stockPad)
                } else if (unlockedStartInsetPx >= 0) {
                    val targetKgStart = (unlockedStartInsetPx - bar.paddingStart).coerceAtLeast(0)
                    if (sbContents.paddingStart != targetKgStart) {
                        sbContents.setPaddingRelative(
                            targetKgStart,
                            sbContents.paddingTop,
                            sbContents.paddingEnd,
                            sbContents.paddingBottom
                        )
                    }
                }
                if (systemIcons != null) {
                    if (trackedEndLayoutListeners.put(systemIcons, true) == null) {
                        systemIcons.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            layoutEndGroup(bar, config)
                        }
                    }
                    if (trackedEndLayoutListeners.put(bar, true) == null) {
                        bar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            layoutEndGroup(bar, config)
                        }
                    }
                    systemIcons.post { layoutEndGroup(bar, config) }
                }
            } else if (sbContents.paddingStart != stockPad.first || sbContents.paddingEnd != stockPad.second) {
                sbContents.setPaddingRelative(
                    stockPad.first,
                    sbContents.paddingTop,
                    stockPad.second,
                    sbContents.paddingBottom
                )
            }
        }

        // Hide only notification icons when enabled; keep stock silent/vibrate/chip icons next to the clock visible.
        if (!isKeyguard) {
            val notifAreaId = res.getIdentifier("notification_icon_area", "id", pkg)
            val notifIconsId = res.getIdentifier("notificationIcons", "id", pkg)
            val startNotifChipId = res.getIdentifier("start_side_notif_and_chip_container", "id", pkg)
            val notifArea = if (notifAreaId != 0) bar.findViewById<View>(notifAreaId) else null
            val notifIcons = if (notifIconsId != 0) bar.findViewById<View>(notifIconsId) else null
            val startNotifChip = if (startNotifChipId != 0) bar.findViewById<ViewGroup>(startNotifChipId) else null
            val hideNotifs = enabled && config.isHideNotificationIcons()
            notifIcons?.visibility = if (hideNotifs) View.GONE else View.VISIBLE
            if (notifArea is ViewGroup) {
                if (hideNotifs) {
                    val hasNonNotifChild = (0 until notifArea.childCount).any { idx ->
                        val child = notifArea.getChildAt(idx)
                        child.id != notifIconsId &&
                            child.javaClass.name != CLS_NOTIFICATION_ICON_CONTAINER &&
                            child.visibility != View.GONE
                    }
                    notifArea.visibility = if (hasNonNotifChild) View.VISIBLE else View.GONE
                } else {
                    notifArea.visibility = View.VISIBLE
                }
            } else {
                notifArea?.visibility = if (hideNotifs) View.GONE else View.VISIBLE
            }
            // Never hide start_side_notif_and_chip_container — OriginOS hosts stock silent/vibrate/chip views there.
            startNotifChip?.visibility = View.VISIBLE

            val clockId = res.getIdentifier("clock", "id", pkg)
            val clock = if (clockId != 0) bar.findViewById<TextView>(clockId) else null
            if (clock != null) {
                synchronized(trackedClocks) {
                    if (trackedClocks.none { it.get() === clock }) {
                        trackedClocks.add(WeakReference(clock))
                    }
                }
                styleClockView(clock, config)
            }
        } else {
            // Keep stock left status icons (silent/vibrate/etc.) visible on lockscreen too.
            val kgLeftIconsId = res.getIdentifier("vivo_keyguard_left_status_icons", "id", pkg)
            if (kgLeftIconsId != 0) {
                bar.findViewById<View>(kgLeftIconsId)?.visibility = View.VISIBLE
            }
            val carrier1Id = res.getIdentifier("keyguard_carrier_text1", "id", pkg)
            val carrier2Id = res.getIdentifier("keyguard_carrier_text2", "id", pkg)
            if (carrier1Id != 0) {
                bar.findViewById<TextView>(carrier1Id)?.let { trackKeyguardCarrierLabel(it, 0, config) }
            }
            if (carrier2Id != 0) {
                bar.findViewById<TextView>(carrier2Id)?.let { trackKeyguardCarrierLabel(it, 1, config) }
            }
            val carrierId = res.getIdentifier("keyguard_carrier_text", "id", pkg)
            val carrier = if (carrierId != 0) bar.findViewById<TextView>(carrierId) else null
            if (carrier != null) {
                val origMargin = synchronized(stockKeyguardCarrierMargin) {
                    stockKeyguardCarrierMargin.getOrPut(carrier) {
                        (carrier.layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart ?: 0
                    }
                }
                if (enabled && config.isIosClockLayout()) {
                    carrier.typeface = StatusBarFont.get(ctx, 600)
                    carrier.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.0f * config.getScaleFactor())
                    carrier.gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    if (unlockedStartInsetPx >= 0) {
                        (carrier.layoutParams as? ViewGroup.MarginLayoutParams)?.let { mlp ->
                            if (mlp.marginStart != 0) {
                                mlp.marginStart = 0
                                carrier.layoutParams = mlp
                            }
                        }
                    }
                } else {
                    (carrier.layoutParams as? ViewGroup.MarginLayoutParams)?.let { mlp ->
                        if (mlp.marginStart != origMargin) {
                            mlp.marginStart = origMargin
                            carrier.layoutParams = mlp
                        }
                    }
                }
            }
        }
    }

    private fun styleClockView(clock: TextView, config: HookConfig) {
        if (!config.isEnabled() || !config.isIosClockLayout()) return
        val ctx = clock.context
        val res = clock.resources
        val pkg = ctx.packageName
        val stockPad = rememberStockClockPadding(clock)

        // Use StatusBarFont (user sfpro.ttf or bundled Inter variable font) with iOS weight 650.
        clock.typeface = StatusBarFont.get(ctx, 650)
        clock.fontFeatureSettings = "tnum"
        clock.letterSpacing = -0.01f
        clock.includeFontPadding = false
        clock.setTextSize(TypedValue.COMPLEX_UNIT_DIP, config.getClockSizeDp() * config.getScaleFactor())
        clock.gravity = Gravity.START or Gravity.CENTER_VERTICAL

        val currentText = clock.text
        if (!currentText.isNullOrEmpty()) {
            val desiredKind = desiredAccessoryKind(config)
            val existingAccessories = if (currentText is Spanned) {
                currentText.getSpans(0, currentText.length, IosStatusAccessorySpan::class.java)
            } else {
                emptyArray()
            }
            val accessoryMatches = when (desiredKind) {
                null -> existingAccessories.isEmpty()
                else -> existingAccessories.size == 1 && existingAccessories[0].kind == desiredKind
            }
            val rawTime = stripAccessoryPlaceholders(currentText)
            val formatted = formatIosClockSpannable(rawTime)
            val hasColonSpan = currentText is Spanned &&
                currentText.getSpans(0, currentText.length, ColonCenterSpan::class.java).isNotEmpty()
            val needsColonSpan = formatted.indexOf(':') >= 0 && !hasColonSpan
            if (formatted.toString() != rawTime.toString() || needsColonSpan || !accessoryMatches) {
                clock.text = appendStatusAccessories(formatted, clock, config)
            }
        }

        // Keep clock paddingEnd=0 so Clock ↔ ringer ↔ notification_icon_area spacing is uniform.
        val lp = clock.layoutParams
        if (lp != null && lp.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
            lp.width = ViewGroup.LayoutParams.WRAP_CONTENT
            clock.layoutParams = lp
        }
        if (clock.paddingStart != stockPad.first || clock.paddingEnd != 0) {
            clock.setPaddingRelative(stockPad.first, clock.paddingTop, 0, clock.paddingBottom)
        }
        if (config.isHideNotificationIcons()) {
            val exceptCapsuleId = res.getIdentifier("status_bar_start_side_except_capsule", "id", pkg)
            val exceptHeadsUpId = res.getIdentifier("status_bar_start_side_except_heads_up", "id", pkg)
            var p = clock.parent
            while (p is View) {
                if (p.id == exceptCapsuleId || p.id == exceptHeadsUpId) {
                    val plp = p.layoutParams
                    if (plp != null && plp.width != ViewGroup.LayoutParams.WRAP_CONTENT) {
                        plp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                        p.layoutParams = plp
                    }
                }
                if (p.id == exceptHeadsUpId) break
                p = p.parent
            }
        }
        applyIslandAvoidanceForClock(clock, config)
    }

    private fun formatIosClockSpannable(raw: CharSequence): CharSequence {
        val normalized = IosStatusRules.formatIosClockText(raw)
        if (!normalized.contains(':')) return normalized
        val ssb = SpannableStringBuilder(normalized)
        for (i in ssb.indices) {
            if (ssb[i] == ':') {
                ssb.setSpan(ColonCenterSpan(), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return ssb
    }

    private fun desiredAccessoryKind(config: HookConfig): IosStatusAccessorySpan.Kind? {
        if (!config.isShowStatusAccessories()) return null
        return when (IosStatusRules.resolveLeadingAccessory(IosStatusStateMonitor.getCurrentNetworkState())) {
            LeadingAccessory.FOCUS -> IosStatusAccessorySpan.Kind.FOCUS
            else -> null
        }
    }

    private fun stripAccessoryPlaceholders(text: CharSequence): CharSequence {
        if (text.indexOf('\uFFFC') < 0) return text
        val sb = StringBuilder(text.length)
        for (i in text.indices) {
            val ch = text[i]
            if (ch != '\uFFFC') sb.append(ch)
        }
        return sb.toString()
    }

    /**
     * Focus moon indicator inline beside the clock. Silent & vibrate use the actual
     * stock OriginOS StatusBarIconView drawables mirrored in [ensureStockRingerView].
     */
    private fun appendStatusAccessories(time: CharSequence, clock: View, config: HookConfig): CharSequence {
        val kind = desiredAccessoryKind(config) ?: return time
        val dm = clock.resources.displayMetrics
        val pt = minOf(dm.widthPixels, dm.heightPixels) / 402f
        val ssb = SpannableStringBuilder(time)
        val at = ssb.length
        ssb.append('\uFFFC')
        ssb.setSpan(IosStatusAccessorySpan(kind, 3.8f * pt, 13.0f * pt), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return ssb
    }

    private class ColonCenterSpan : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.baselineShift -= (tp.textSize * 0.065f).roundToInt()
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.baselineShift -= (tp.textSize * 0.065f).roundToInt()
        }
    }

    private fun hookClock(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val cls = XposedHelpers.findClass(CLS_CLOCK, classLoader)
            val reassert = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val clock = param.thisObject as? TextView ?: return
                    val id = runCatching { XposedHelpers.getObjectField(clock, "mIconManagerID") as? String }.getOrNull()
                    if (id == "Top_Status_Bar") {
                        styleClockView(clock, config)
                    }
                }
            }
            XposedBridge.hookAllMethods(cls, "updateClock", reassert)
            XposedBridge.hookAllMethods(cls, "onDarkChanged", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isIosClockLayout()) return
                    val clock = param.thisObject as? TextView ?: return
                    val id = runCatching { XposedHelpers.getObjectField(clock, "mIconManagerID") as? String }.getOrNull()
                    if (id != "Top_Status_Bar") return
                    val darkIntensity = (param.args.getOrNull(1) as? Float) ?: 0f
                    val fgColor = IosBatteryDrawer.resolveFgColor(darkIntensity, clock.currentTextColor)
                    clock.setTextColor(fgColor)
                    var p = clock.parent
                    while (p is ViewGroup) {
                        if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW) {
                            synchronized(stockRingerViews) { stockRingerViews[p] }?.drawable?.setTint(fgColor)
                            break
                        }
                        p = p.parent
                    }
                }
            })
            XposedBridge.hookAllMethods(cls, "onConfigurationChanged", reassert)
            XposedBridge.hookAllMethods(cls, "getSmallTime", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (!config.isEnabled() || !config.isIosClockLayout()) return
                    val clock = param.thisObject as? TextView ?: return
                    val id = runCatching { XposedHelpers.getObjectField(clock, "mIconManagerID") as? String }.getOrNull()
                    if (id != "Top_Status_Bar") return
                    val res = param.result as? CharSequence ?: return
                    param.result = appendStatusAccessories(formatIosClockSpannable(res), clock, config)
                }
            })
        }.onFailure { XposedBridge.log("StatusOS: Clock hook failed: $it") }
    }

    private fun hookNotificationIconContainer(classLoader: ClassLoader, config: HookConfig) {
        runCatching {
            val cls = XposedHelpers.findClass(CLS_NOTIFICATION_ICON_CONTAINER, classLoader)
            // Hook the declaring class because NotificationIconContainer doesn't override setVisibility.
            val syncHook = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? ViewGroup ?: return
                    if (!isInsidePhoneStatusBar(view)) return
                    if (config.isEnabled() && config.isHideNotificationIcons()) {
                        if (view.visibility != View.GONE) view.visibility = View.GONE
                        return
                    }
                    if (view.visibility == View.GONE) {
                        view.visibility = View.VISIBLE
                    }
                    if (config.isEnabled()) {
                        applyHorizontalNotificationStack(view)
                    }
                }
            }
            XposedBridge.hookAllMethods(cls, "updateState", syncHook)
            XposedBridge.hookAllMethods(cls, "onLayout", syncHook)
            runCatching { XposedBridge.hookAllMethods(cls, "applyIconStates", syncHook) }
        }.onFailure { XposedBridge.log("StatusOS: NotificationIconContainer hook failed: $it") }
    }

    private fun readNotificationPostTime(child: View): Long {
        val sbn = runCatching { XposedHelpers.callMethod(child, "getStatusBarNotification") }.getOrNull()
            ?: runCatching { XposedHelpers.getObjectField(child, "mNotification") }.getOrNull()
            ?: return 0L
        return runCatching { XposedHelpers.callMethod(sbn, "getPostTime") as? Long }.getOrNull()
            ?: runCatching { XposedHelpers.getLongField(sbn, "postTime") }.getOrNull()
            ?: 0L
    }

    private fun isNotificationIconView(child: View): Boolean {
        val sbn = runCatching { XposedHelpers.callMethod(child, "getStatusBarNotification") }.getOrNull()
            ?: runCatching { XposedHelpers.getObjectField(child, "mNotification") }.getOrNull()
        if (sbn == null) return false
        val iconObj = runCatching { XposedHelpers.getObjectField(child, "mIcon") }.getOrNull() ?: return true
        return runCatching { XposedHelpers.getBooleanField(iconObj, "visible") }.getOrDefault(true)
    }

    private fun setNotifIconVisibleState(child: View, state: Int) {
        val called = runCatching {
            XposedHelpers.callMethod(child, "setVisibleState", state, false)
            true
        }.getOrDefault(false)
        if (!called) {
            runCatching { XposedHelpers.setIntField(child, "mVisibleState", state) }
        }
    }

    private fun applyHorizontalNotificationStack(container: ViewGroup) {
        val count = container.childCount
        if (count == 0) return

        data class Entry(val view: View, val postTime: Long, val index: Int)
        val active = ArrayList<Entry>(count)
        for (i in 0 until count) {
            val child = container.getChildAt(i)
            if (isNotificationIconView(child)) {
                active.add(Entry(child, readNotificationPostTime(child), i))
            } else {
                // Hide overflow dot/more icon while custom horizontal stacking is active.
                child.alpha = 0f
                child.translationX = 0f
                child.translationZ = 0f
                setNotifIconVisibleState(child, 2) // STATE_HIDDEN
            }
        }
        if (active.isEmpty()) return

        // Newest notifications first; preserve original order on identical timestamps.
        active.sortWith(compareByDescending<Entry> { it.postTime }.thenBy { it.index })

        val d = container.resources.displayMetrics.density
        val maxUnstacked = 4
        val maxStackedVisible = 3
        val totalVisible = minOf(active.size, maxUnstacked + maxStackedVisible)
        val unstackedCount = minOf(active.size, maxUnstacked)
        val stackedCount = (totalVisible - unstackedCount).coerceAtLeast(0)

        val baseIconW = active.first().view.width.takeIf { it > 0 } ?: (14f * d).roundToInt()
        val normalGapPx = 3.5f * d
        val stackPeekPx = 5.5f * d
        val maxContainerW = container.width
        val maxX = if (maxContainerW > 0) (maxContainerW - baseIconW).coerceAtLeast(0).toFloat() else Float.MAX_VALUE

        val rawSpan = if (totalVisible <= 1) {
            0f
        } else {
            (unstackedCount - 1).coerceAtLeast(0) * (baseIconW + normalGapPx) + stackedCount * stackPeekPx
        }
        val fitScale = if (maxX < Float.MAX_VALUE && rawSpan > maxX && rawSpan > 0f) maxX / rawSpan else 1f
        val stepNormal = (baseIconW + normalGapPx) * fitScale
        val stepStack = stackPeekPx * fitScale

        for (i in active.indices) {
            val child = active[i].view
            if (i < unstackedCount) {
                setNotifIconVisibleState(child, 0) // STATE_ICON
                child.visibility = View.VISIBLE
                child.alpha = 1f
                child.scaleX = 1f
                child.scaleY = 1f
                child.translationX = (i * stepNormal).coerceAtMost(maxX)
                child.translationZ = (totalVisible - i).toFloat() * d
            } else if (i < totalVisible) {
                val stackIdx = i - unstackedCount + 1 // 1..3
                val baseX = (unstackedCount - 1).coerceAtLeast(0) * stepNormal
                val scale = (1f - stackIdx * 0.07f).coerceAtLeast(0.76f)
                val alpha = (1f - stackIdx * 0.16f).coerceAtLeast(0.48f)
                setNotifIconVisibleState(child, 0) // STATE_ICON
                child.visibility = View.VISIBLE
                child.alpha = alpha
                child.scaleX = scale
                child.scaleY = scale
                child.translationX = (baseX + stackIdx * stepStack).coerceAtMost(maxX)
                child.translationZ = (totalVisible - i).toFloat() * d
            } else {
                setNotifIconVisibleState(child, 2) // STATE_HIDDEN
                child.alpha = 0f
                child.scaleX = 0.7f
                child.scaleY = 0.7f
                child.translationX = maxX.takeIf { it < Float.MAX_VALUE } ?: 0f
                child.translationZ = 0f
            }
        }
    }

    private fun isInsidePhoneStatusBar(view: View): Boolean {
        var p = view.parent
        while (p is View) {
            if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW) return true
            p = p.parent
        }
        return false
    }

    private fun resolveAreaTint(view: View, fallbackTint: Int): Int {
        val textColor = runCatching { XposedHelpers.getIntField(view, "mTextColor") }.getOrDefault(0)
        return if (Color.alpha(textColor) >= 16) textColor else fallbackTint
    }

    private fun dpToPx(context: Context, dp: Float): Int =
        (dp * context.resources.displayMetrics.density).roundToInt()

    private fun isPortraitSplitQsBattery(view: View): Boolean {
        if (view.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return false
        var p: Any? = view
        while (p is View) {
            if (p.javaClass.name == CLS_SPLIT_QS_STATUS_BAR) return true
            p = p.parent
        }
        return false
    }

    private fun batteryWidthPx(view: View, density: Float, scale: Float): Int =
        if (isPortraitSplitQsBattery(view)) {
            IosControlCenterRenderer.groupWidthPx(view.resources)
        } else {
            IosBatteryDrawer.measureWidthPx(density, scale)
        }

    private fun rememberStockSbPadding(sbContents: View): Pair<Int, Int> =
        synchronized(stockSbPadding) {
            stockSbPadding.getOrPut(sbContents) { sbContents.paddingStart to sbContents.paddingEnd }
        }

    private fun rememberStockClockPadding(clock: TextView): Pair<Int, Int> =
        synchronized(stockClockPadding) {
            stockClockPadding.getOrPut(clock) { clock.paddingStart to clock.paddingEnd }
        }

    private fun captureUnlockedInsets(bar: ViewGroup, sbContents: View, stockPad: Pair<Int, Int>): Boolean {
        val clockId = bar.resources.getIdentifier("clock", "id", bar.context.packageName)
        val clockStart = if (clockId != 0) {
            bar.findViewById<TextView>(clockId)?.let { rememberStockClockPadding(it).first } ?: 0
        } else {
            0
        }
        val nextStart = bar.paddingStart + stockPad.first + clockStart
        val nextEnd = bar.paddingEnd + stockPad.second
        val changed = nextStart != unlockedStartInsetPx || nextEnd != unlockedEndInsetPx
        unlockedStartInsetPx = nextStart
        unlockedEndInsetPx = nextEnd
        return changed
    }

    private fun syncTrackedKeyguardBars(config: HookConfig) {
        val snapshot = synchronized(trackedBars) {
            trackedBars.removeAll { it.get() == null }
            trackedBars.mapNotNull { it.get() }.filter { it.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW }
        }
        snapshot.forEach { kgBar ->
            kgBar.post { applyBarLayout(kgBar, config) }
        }
    }

    private fun stockStartPaddingPx(clock: View): Int {
        var total = 0
        var p: Any? = clock
        while (p is View) {
            total += synchronized(stockSbPadding) { stockSbPadding[p]?.first } ?: p.paddingStart
            if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW ||
                p.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW
            ) {
                break
            }
            p = p.parent
        }
        return total
    }

    private fun clockRestingLeftInBarPx(clock: View): Int {
        var left = clock.left
        var p = clock.parent
        while (p is View) {
            if (p.javaClass.name == CLS_PHONE_STATUS_BAR_VIEW ||
                p.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW
            ) {
                break
            }
            left += p.left
            p = p.parent
        }
        return left
    }

    /** Compute left/right status bar bounds around the camera cutout and active island. */
    private fun earsPx(view: View, withIsland: Boolean): FloatArray {
        val dm = view.resources.displayMetrics
        val w = dm.widthPixels
        val isPortrait = dm.heightPixels >= dm.widthPixels
        val displayCutout = view.rootWindowInsets?.displayCutout
        val cut = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            displayCutout?.boundingRectTop
        } else {
            displayCutout?.boundingRects?.firstOrNull { it.top == 0 }
        }
        val hasCut = cut != null && !cut.isEmpty
        return IosStatusRules.iosEarsPx(
            screenWidthPx = w,
            cutoutLeftPx = if (hasCut) cut!!.left.toFloat() else w * 0.5f,
            cutoutRightPx = if (hasCut) cut!!.right.toFloat() else w * 0.5f,
            islandWidthPx = if (withIsland) currentIslandWidthPx else 0f,
            islandTranslationXPx = if (withIsland) currentIslandAvoidTxPx else 0f,
            useVirtualIsland = isPortrait,
            baseWidthPx = minOf(dm.widthPixels, dm.heightPixels)
        )
    }

    private fun resolveSbContentsId(res: android.content.res.Resources, pkg: String): Int {
        if (cachedSbContentsId == 0) cachedSbContentsId = res.getIdentifier("status_bar_contents", "id", pkg)
        return cachedSbContentsId
    }

    private fun resolveSystemIconsId(res: android.content.res.Resources, pkg: String): Int {
        if (cachedSystemIconsId == 0) cachedSystemIconsId = res.getIdentifier("system_icons", "id", pkg)
        return cachedSystemIconsId
    }

    private fun resolveBatteryId(res: android.content.res.Resources, pkg: String): Int {
        if (cachedBatteryId == 0) cachedBatteryId = res.getIdentifier("battery", "id", pkg)
        return cachedBatteryId
    }

    /**
     * Positions the trailing network cluster and battery flush with the device's stock right padding.
     * On the lockscreen bar, mirrors the unlocked bar's exact effective end inset so both match identically.
     */
    private fun layoutEndGroup(bar: ViewGroup, config: HookConfig) {
        if (!config.isEnabled()) return
        val isKeyguard = bar.javaClass.name == CLS_KEYGUARD_STATUS_BAR_VIEW
        if (isKeyguard && !config.isSyncKeyguard()) return
        if (bar.width <= 0) return

        val res = bar.resources
        val pkg = bar.context.packageName
        val sbId = resolveSbContentsId(res, pkg)
        val iconsId = resolveSystemIconsId(res, pkg)
        val batId = resolveBatteryId(res, pkg)
        if (sbId == 0 || iconsId == 0 || batId == 0) return

        val sbContents = bar.findViewById<View>(sbId) ?: return
        val systemIcons = bar.findViewById<ViewGroup>(iconsId) ?: return
        val batteryView = systemIcons.findViewById<View>(batId) ?: return
        val batteryW = batteryView.width.toFloat()
        if (batteryW <= 0f) return

        val stockPad = rememberStockSbPadding(sbContents)
        if (!isKeyguard) {
            if (captureUnlockedInsets(bar, sbContents, stockPad)) {
                syncTrackedKeyguardBars(config)
            }
        }
        val effectiveStockPadEnd = if (isKeyguard && unlockedEndInsetPx >= 0) {
            (unlockedEndInsetPx - bar.paddingEnd).coerceAtLeast(0)
        } else {
            stockPad.second
        }
        val cluster = systemIcons.findViewWithTag<IosNetworkClusterView>(TAG_CLUSTER)
        val isTopBar = cluster == null || (synchronized(clusterIsTopBar) { clusterIsTopBar[cluster] } ?: true)
        val islandActive = isTopBar && currentIslandWidthPx > 0f
        val dm = res.displayMetrics
        val isPortrait = dm.heightPixels >= dm.widthPixels
        val ears = earsPx(sbContents, withIsland = islandActive)
        val barRight = (bar.width - bar.paddingEnd).toFloat()
        val stockRight = barRight - effectiveStockPadEnd.coerceAtLeast(0)
        val maxExtraShift = if (!isKeyguard && islandActive) (ears[3] - barRight).coerceAtLeast(0f) else 0f

        val clusterBudgetPx = if (islandActive) {
            (maxOf(ears[3], stockRight) - ears[2] - batteryW).roundToInt().coerceAtLeast(0)
        } else {
            Int.MAX_VALUE
        }
        cluster?.updateMaxAllowedWidth(clusterBudgetPx)
        val drawnClusterW = if (cluster != null && cluster.visibility == View.VISIBLE) {
            cluster.resolveDrawnWidthPx(clusterBudgetPx)
        } else {
            0f
        }
        val fullClusterW = if (cluster != null && cluster.visibility == View.VISIBLE) {
            cluster.resolveDrawnWidthPx(Int.MAX_VALUE)
        } else {
            0f
        }

        val earStart = if (isPortrait || islandActive) {
            ears[2]
        } else {
            (stockRight - (drawnClusterW + batteryW)).coerceAtLeast(ears[2])
        }
        val placement = IosStatusRules.resolveTrailingGroupPlacement(
            earStartPx = earStart,
            earEndPx = ears[3],
            barRightPx = barRight,
            batteryWidthPx = batteryW,
            drawnClusterWidthPx = drawnClusterW,
            fullClusterWidthPx = fullClusterW,
            maxExtraRightShiftPx = maxExtraShift,
            stockPaddingEndPx = effectiveStockPadEnd
        )

        if (sbContents.paddingEnd != placement.paddingEndPx) {
            sbContents.setPaddingRelative(
                sbContents.paddingStart,
                sbContents.paddingTop,
                placement.paddingEndPx,
                sbContents.paddingBottom
            )
        }

        val shiftX = placement.extraBatteryShiftPx
        if (shiftX > 0f) {
            var p: Any? = systemIcons
            while (p is ViewGroup) {
                if (p.clipChildren) p.clipChildren = false
                if (p.clipToPadding) p.clipToPadding = false
                if (p === bar) break
                p = p.parent
            }
        }
        if (kotlin.math.abs(batteryView.translationX - shiftX) >= 0.5f) {
            batteryView.translationX = shiftX
        }
        if (cluster != null && kotlin.math.abs(cluster.translationX - shiftX) >= 0.5f) {
            cluster.translationX = shiftX
        }
    }
}
