package io.github.xkkabishou.vtios.config

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

/**
 * 由模块设置页写入，通过框架共享给相应宿主。
 */
class PrefsStore(context: Context) {

    val isWorldReadableActive: Boolean
    private val prefs: SharedPreferences

    init {
        val (resolved, worldReadable) = openPreferences(context.applicationContext)
        prefs = resolved
        isWorldReadableActive = worldReadable
    }

    var iosControlCenter: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_IOS_CONTROL_CENTER, IosBarConfig.DEFAULT_IOS_CONTROL_CENTER)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_IOS_CONTROL_CENTER, value).apply()

    var videoBrightness: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_VIDEO_BRIGHTNESS, IosBarConfig.DEFAULT_VIDEO_BRIGHTNESS)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_VIDEO_BRIGHTNESS, value).apply()

    var iosVolume: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_IOS_VOLUME, IosBarConfig.DEFAULT_IOS_VOLUME)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_IOS_VOLUME, value).apply()

    var unifiedCorners: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_UNIFIED_CORNERS, IosBarConfig.DEFAULT_UNIFIED_CORNERS)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_UNIFIED_CORNERS, value).apply()

    var isEnabled: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_ENABLED, IosBarConfig.DEFAULT_ENABLED)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_ENABLED, value).apply()

    var isHideNotificationIcons: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_HIDE_NOTIFICATION_ICONS,
            IosBarConfig.DEFAULT_HIDE_NOTIFICATION_ICONS
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_HIDE_NOTIFICATION_ICONS, value).apply()

    var isIosClockLayout: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_IOS_CLOCK_LAYOUT, IosBarConfig.DEFAULT_IOS_CLOCK_LAYOUT)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_IOS_CLOCK_LAYOUT, value).apply()

    var isDualSimStacked: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_DUAL_SIM_STACKED, IosBarConfig.DEFAULT_DUAL_SIM_STACKED)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_DUAL_SIM_STACKED, value).apply()

    var isIosBatteryCapsule: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_IOS_BATTERY_CAPSULE,
            IosBarConfig.DEFAULT_IOS_BATTERY_CAPSULE
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_IOS_BATTERY_CAPSULE, value).apply()

    var isSyncKeyguard: Boolean
        get() = prefs.getBoolean(IosBarConfig.KEY_SYNC_KEYGUARD, IosBarConfig.DEFAULT_SYNC_KEYGUARD)
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_SYNC_KEYGUARD, value).apply()

    var isHideNonAppleIcons: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_HIDE_NON_APPLE_ICONS,
            IosBarConfig.DEFAULT_HIDE_NON_APPLE_ICONS
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_HIDE_NON_APPLE_ICONS, value).apply()

    var isShowStatusAccessories: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_SHOW_STATUS_ACCESSORIES,
            IosBarConfig.DEFAULT_SHOW_STATUS_ACCESSORIES
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_SHOW_STATUS_ACCESSORIES, value).apply()

    var isShowVolteVonr: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_SHOW_VOLTE_VONR,
            IosBarConfig.DEFAULT_SHOW_VOLTE_VONR
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_SHOW_VOLTE_VONR, value).apply()

    var isShowNetworkSpeed: Boolean
        get() = prefs.getBoolean(
            IosBarConfig.KEY_SHOW_NETWORK_SPEED,
            IosBarConfig.DEFAULT_SHOW_NETWORK_SPEED
        )
        set(value) = prefs.edit().putBoolean(IosBarConfig.KEY_SHOW_NETWORK_SPEED, value).apply()

    var scalePercent: Int
        get() = prefs.getInt(IosBarConfig.KEY_SCALE_PERCENT, IosBarConfig.DEFAULT_SCALE_PERCENT)
            .coerceIn(IosBarConfig.MIN_SCALE_PERCENT, IosBarConfig.MAX_SCALE_PERCENT)
        set(value) = prefs.edit().putInt(
            IosBarConfig.KEY_SCALE_PERCENT,
            value.coerceIn(IosBarConfig.MIN_SCALE_PERCENT, IosBarConfig.MAX_SCALE_PERCENT)
        ).apply()

    var clockSizeDpX10: Int
        get() = prefs.getInt(IosBarConfig.KEY_CLOCK_SIZE_DP_X10, IosBarConfig.DEFAULT_CLOCK_SIZE_DP_X10)
            .coerceIn(IosBarConfig.MIN_CLOCK_SIZE_DP_X10, IosBarConfig.MAX_CLOCK_SIZE_DP_X10)
        set(value) = prefs.edit().putInt(
            IosBarConfig.KEY_CLOCK_SIZE_DP_X10,
            value.coerceIn(IosBarConfig.MIN_CLOCK_SIZE_DP_X10, IosBarConfig.MAX_CLOCK_SIZE_DP_X10)
        ).apply()

    private companion object {
        @Suppress("DEPRECATION")
        @SuppressLint("WorldReadableFiles")
        private fun openPreferences(context: Context): Pair<SharedPreferences, Boolean> {
            return try {
                val p = context.getSharedPreferences(IosBarConfig.PREFS_NAME, Context.MODE_WORLD_READABLE)
                p to true
            } catch (_: SecurityException) {
                context.getSharedPreferences(IosBarConfig.PREFS_NAME, Context.MODE_PRIVATE) to false
            }
        }
    }
}
