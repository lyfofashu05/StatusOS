package io.github.xkkabishou.vtios.config

import io.github.xkkabishou.vtios.BuildConfig

object IosBarConfig {
    const val MODULE_PACKAGE = BuildConfig.APPLICATION_ID
    const val SYSTEMUI_PACKAGE = "com.android.systemui"
    const val LAUNCHER_PACKAGE = "com.bbk.launcher2"
    const val SETTINGS_PACKAGE = "com.android.settings"
    const val PREFS_NAME = "vtios_prefs"

    const val ACTION_RELOAD_CONFIG = "$MODULE_PACKAGE.ACTION_RELOAD_CONFIG"
    const val ACTION_PREVIEW_OVERRIDE = "$MODULE_PACKAGE.ACTION_PREVIEW_OVERRIDE"
    const val ACTION_WFC_FORCE_REQUEST = "$MODULE_PACKAGE.ACTION_WFC_FORCE_REQUEST"
    const val ACTION_WFC_STATUS_REQUEST = "$MODULE_PACKAGE.ACTION_WFC_STATUS_REQUEST"
    const val ACTION_WFC_STATUS_CHANGED = "$MODULE_PACKAGE.ACTION_WFC_STATUS_CHANGED"
    const val ACTION_WFC_AUTH_TOKEN = "$MODULE_PACKAGE.ACTION_WFC_AUTH_TOKEN"

    const val EXTRA_CALLER_TOKEN = "caller_token"
    const val EXTRA_REPLY_MESSENGER = "reply_messenger"
    const val EXTRA_TILE_LISTENING = "tile_listening"
    const val MSG_WFC_STATUS_CHANGED = 1
    const val EXTRA_WFC_ACTIVE = "wfc_active"
    const val EXTRA_WFC_KICKING = "wfc_kicking"
    const val EXTRA_WFC_STAGE = "wfc_stage"
    const val EXTRA_WFC_TARGET_SUB_ID = "wfc_target_sub_id"
    const val EXTRA_WFC_CARRIER_LABEL = "wfc_carrier_label"
    const val EXTRA_WFC_LAST_RESULT = "wfc_last_result"
    const val EXTRA_WFC_WIFI_CONNECTED = "wfc_wifi_connected"
    const val EXTRA_WFC_HAS_UNREGISTERED = "wfc_has_unregistered"
    const val EXTRA_WFC_FORCED = "wfc_forced"
    const val EXTRA_WFC_FORCE_ENABLE = "wfc_force_enable"

    // 旧键仅控制状态栏。已有安装升级时不自动改变控制中心的主题。
    const val KEY_IOS_CONTROL_CENTER = "ios_control_center"
    const val DEFAULT_IOS_CONTROL_CENTER = false
    // 升级保留原来的显示策略。用户单独启用后才处理视频手势。
    const val KEY_VIDEO_BRIGHTNESS = "video_brightness_continuity"
    const val DEFAULT_VIDEO_BRIGHTNESS = false
    const val KEY_IOS_VOLUME = "ios_volume"
    const val KEY_UNIFIED_CORNERS = "unified_corners"
    const val DEFAULT_IOS_VOLUME = true
    const val DEFAULT_UNIFIED_CORNERS = true
    const val KEY_ENABLED = "enabled"
    const val KEY_HIDE_NOTIFICATION_ICONS = "hide_notification_icons"
    const val KEY_IOS_CLOCK_LAYOUT = "ios_clock_layout"
    const val KEY_DUAL_SIM_STACKED = "dual_sim_stacked"
    const val KEY_IOS_BATTERY_CAPSULE = "ios_battery_capsule"
    const val KEY_SYNC_KEYGUARD = "sync_keyguard"
    const val KEY_HIDE_NON_APPLE_ICONS = "hide_non_apple_icons"
    const val KEY_SHOW_STATUS_ACCESSORIES = "show_status_accessories"
    const val KEY_SHOW_VOLTE_VONR = "show_volte_vonr"
    const val KEY_SHOW_NETWORK_SPEED = "show_network_speed"
    const val KEY_SCALE_PERCENT = "scale_percent"
    const val KEY_CLOCK_SIZE_DP_X10 = "clock_size_dp_x10"

    const val DEFAULT_ENABLED = true
    const val DEFAULT_HIDE_NOTIFICATION_ICONS = true
    const val DEFAULT_IOS_CLOCK_LAYOUT = true
    const val DEFAULT_DUAL_SIM_STACKED = true
    const val DEFAULT_IOS_BATTERY_CAPSULE = true
    const val DEFAULT_SYNC_KEYGUARD = true
    const val DEFAULT_HIDE_NON_APPLE_ICONS = false
    const val DEFAULT_SHOW_STATUS_ACCESSORIES = true
    const val DEFAULT_SHOW_VOLTE_VONR = true
    const val DEFAULT_SHOW_NETWORK_SPEED = true
    const val DEFAULT_SCALE_PERCENT = 100
    const val DEFAULT_CLOCK_SIZE_DP_X10 = 150

    const val MIN_SCALE_PERCENT = 85
    const val MAX_SCALE_PERCENT = 115
    const val MIN_CLOCK_SIZE_DP_X10 = 130
    const val MAX_CLOCK_SIZE_DP_X10 = 180
}
