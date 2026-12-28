package io.github.xkkabishou.vtios.config

import android.os.SystemClock
import de.robv.android.xposed.XSharedPreferences

/**
 * 各宿主读取共享配置，状态栏设置按需刷新。
 */
class HookConfig {
    private val prefs: XSharedPreferences? = runCatching {
        XSharedPreferences(IosBarConfig.MODULE_PACKAGE, IosBarConfig.PREFS_NAME).apply {
            makeWorldReadable()
        }
    }.getOrNull()

    @Volatile
    private var lastCheckUptimeMs: Long = 0L

    fun forceReload() {
        synchronized(this) {
            lastCheckUptimeMs = SystemClock.uptimeMillis()
            runCatching { prefs?.reload() }
        }
    }

    private fun refreshIfNeeded(): XSharedPreferences? {
        val current = prefs ?: return null
        val now = SystemClock.uptimeMillis()
        if (now - lastCheckUptimeMs >= RELOAD_THROTTLE_MS) {
            synchronized(this) {
                if (now - lastCheckUptimeMs >= RELOAD_THROTTLE_MS) {
                    lastCheckUptimeMs = now
                    runCatching {
                        if (current.hasFileChanged()) {
                            current.reload()
                        }
                    }
                }
            }
        }
        return current
    }

    // 控制中心与通知会缓存轮廓。进程启动时读一次，避免拖动音量时反复访问偏好文件。
    fun surfaceOptions(): SurfaceOptions {
        val current = checkNotNull(refreshIfNeeded()) { "Unable to read VTIOS shared preferences" }
        return SurfaceOptions(
            current.getBoolean(IosBarConfig.KEY_IOS_VOLUME, IosBarConfig.DEFAULT_IOS_VOLUME),
            current.getBoolean(IosBarConfig.KEY_UNIFIED_CORNERS, IosBarConfig.DEFAULT_UNIFIED_CORNERS),
            current.getBoolean(IosBarConfig.KEY_IOS_CONTROL_CENTER, IosBarConfig.DEFAULT_IOS_CONTROL_CENTER)
        )
    }

    fun videoBrightness(): Boolean =
        checkNotNull(refreshIfNeeded()) { "Unable to read VTIOS brightness continuity preferences" }
            .getBoolean(IosBarConfig.KEY_VIDEO_BRIGHTNESS, IosBarConfig.DEFAULT_VIDEO_BRIGHTNESS)

    fun isEnabled(): Boolean =
        refreshIfNeeded()?.getBoolean(IosBarConfig.KEY_ENABLED, IosBarConfig.DEFAULT_ENABLED)
            ?: IosBarConfig.DEFAULT_ENABLED

    fun isHideNotificationIcons(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_HIDE_NOTIFICATION_ICONS,
            IosBarConfig.DEFAULT_HIDE_NOTIFICATION_ICONS
        ) ?: IosBarConfig.DEFAULT_HIDE_NOTIFICATION_ICONS

    fun isIosClockLayout(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_IOS_CLOCK_LAYOUT,
            IosBarConfig.DEFAULT_IOS_CLOCK_LAYOUT
        ) ?: IosBarConfig.DEFAULT_IOS_CLOCK_LAYOUT

    fun isDualSimStacked(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_DUAL_SIM_STACKED,
            IosBarConfig.DEFAULT_DUAL_SIM_STACKED
        ) ?: IosBarConfig.DEFAULT_DUAL_SIM_STACKED

    fun isIosBatteryCapsule(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_IOS_BATTERY_CAPSULE,
            IosBarConfig.DEFAULT_IOS_BATTERY_CAPSULE
        ) ?: IosBarConfig.DEFAULT_IOS_BATTERY_CAPSULE

    fun isSyncKeyguard(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_SYNC_KEYGUARD,
            IosBarConfig.DEFAULT_SYNC_KEYGUARD
        ) ?: IosBarConfig.DEFAULT_SYNC_KEYGUARD

    fun isHideNonAppleIcons(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_HIDE_NON_APPLE_ICONS,
            IosBarConfig.DEFAULT_HIDE_NON_APPLE_ICONS
        ) ?: IosBarConfig.DEFAULT_HIDE_NON_APPLE_ICONS

    fun isShowStatusAccessories(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_SHOW_STATUS_ACCESSORIES,
            IosBarConfig.DEFAULT_SHOW_STATUS_ACCESSORIES
        ) ?: IosBarConfig.DEFAULT_SHOW_STATUS_ACCESSORIES

    fun isShowVolteVonr(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_SHOW_VOLTE_VONR,
            IosBarConfig.DEFAULT_SHOW_VOLTE_VONR
        ) ?: IosBarConfig.DEFAULT_SHOW_VOLTE_VONR

    fun isShowNetworkSpeed(): Boolean =
        refreshIfNeeded()?.getBoolean(
            IosBarConfig.KEY_SHOW_NETWORK_SPEED,
            IosBarConfig.DEFAULT_SHOW_NETWORK_SPEED
        ) ?: IosBarConfig.DEFAULT_SHOW_NETWORK_SPEED

    fun getScaleFactor(): Float {
        val pct = refreshIfNeeded()?.getInt(
            IosBarConfig.KEY_SCALE_PERCENT,
            IosBarConfig.DEFAULT_SCALE_PERCENT
        ) ?: IosBarConfig.DEFAULT_SCALE_PERCENT
        return pct.coerceIn(IosBarConfig.MIN_SCALE_PERCENT, IosBarConfig.MAX_SCALE_PERCENT) / 100f
    }

    fun getClockSizeDp(): Float {
        val raw = refreshIfNeeded()?.getInt(
            IosBarConfig.KEY_CLOCK_SIZE_DP_X10,
            IosBarConfig.DEFAULT_CLOCK_SIZE_DP_X10
        ) ?: IosBarConfig.DEFAULT_CLOCK_SIZE_DP_X10
        return raw.coerceIn(IosBarConfig.MIN_CLOCK_SIZE_DP_X10, IosBarConfig.MAX_CLOCK_SIZE_DP_X10) / 10f
    }

    private companion object {
        private const val RELOAD_THROTTLE_MS = 500L
    }
}
