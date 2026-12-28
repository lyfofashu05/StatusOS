package io.github.lyfofashu05.statusos.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.model.WifiCallingTileState

/**
 * 将系统界面报告的最新 Wi-Fi 通话磁贴状态保存在进程内存和 SharedPreferences 中。
 */
object WifiCallingTileStateStore {

    private const val PREFS_TILE = "statusos_wfc_tile"
    private const val KEY_ACTIVE = "active"
    private const val KEY_KICKING = "kicking"
    private const val KEY_STAGE = "stage"
    private const val KEY_TARGET_SUB_ID = "target_sub_id"
    private const val KEY_CARRIER_LABEL = "carrier_label"
    private const val KEY_LAST_RESULT = "last_result"
    private const val KEY_WIFI_CONNECTED = "wifi_connected"
    private const val KEY_HAS_UNREGISTERED = "has_unregistered"
    private const val KEY_SYNCED = "synced"
    private const val KEY_FORCED = "forced"
    private const val KEY_UPDATED_AT_MS = "updated_at_ms"
    private const val STALE_KICK_TIMEOUT_MS = 50_000L

    @Volatile
    private var cached: WifiCallingTileState? = null
    @Volatile
    private var cachedAtMs: Long = 0L

    fun read(context: Context): WifiCallingTileState {
        val now = System.currentTimeMillis()
        cached?.let { state ->
            return if (state.kicking && now - cachedAtMs > STALE_KICK_TIMEOUT_MS) {
                state.copy(kicking = false, kickStage = 0)
            } else {
                state
            }
        }
        val prefs = context.applicationContext.getSharedPreferences(PREFS_TILE, Context.MODE_PRIVATE)
        val savedAt = prefs.getLong(KEY_UPDATED_AT_MS, 0L)
        val rawKicking = prefs.getBoolean(KEY_KICKING, false)
        val kicking = rawKicking && (now - savedAt in 0..STALE_KICK_TIMEOUT_MS)
        val loaded = WifiCallingTileState(
            active = prefs.getBoolean(KEY_ACTIVE, false),
            kicking = kicking,
            kickStage = if (kicking) prefs.getInt(KEY_STAGE, 0) else 0,
            targetSubId = prefs.getInt(KEY_TARGET_SUB_ID, -1),
            carrierLabel = prefs.getString(KEY_CARRIER_LABEL, "").orEmpty(),
            lastResult = prefs.getString(KEY_LAST_RESULT, "").orEmpty(),
            wifiConnected = prefs.getBoolean(KEY_WIFI_CONNECTED, false),
            hasUnregisteredWfcSim = prefs.getBoolean(KEY_HAS_UNREGISTERED, false),
            synced = prefs.getBoolean(KEY_SYNCED, false),
            forced = prefs.getBoolean(KEY_FORCED, false)
        )
        cached = loaded
        cachedAtMs = savedAt
        return loaded
    }

    fun write(context: Context, state: WifiCallingTileState) {
        val now = System.currentTimeMillis()
        cached = state
        cachedAtMs = now
        context.applicationContext.getSharedPreferences(PREFS_TILE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ACTIVE, state.active)
            .putBoolean(KEY_KICKING, state.kicking)
            .putInt(KEY_STAGE, state.kickStage)
            .putInt(KEY_TARGET_SUB_ID, state.targetSubId)
            .putString(KEY_CARRIER_LABEL, state.carrierLabel)
            .putString(KEY_LAST_RESULT, state.lastResult)
            .putBoolean(KEY_WIFI_CONNECTED, state.wifiConnected)
            .putBoolean(KEY_HAS_UNREGISTERED, state.hasUnregisteredWfcSim)
            .putBoolean(KEY_SYNCED, state.synced)
            .putBoolean(KEY_FORCED, state.forced)
            .putLong(KEY_UPDATED_AT_MS, now)
            .apply()
    }

    fun updateFromIntent(context: Context, intent: Intent): WifiCallingTileState =
        updateFromBundle(context, intent.extras ?: Bundle.EMPTY)

    fun updateFromBundle(context: Context, extras: Bundle): WifiCallingTileState {
        val state = WifiCallingTileState(
            active = extras.getBoolean(IosBarConfig.EXTRA_WFC_ACTIVE, false),
            kicking = extras.getBoolean(IosBarConfig.EXTRA_WFC_KICKING, false),
            kickStage = extras.getInt(IosBarConfig.EXTRA_WFC_STAGE, 0),
            targetSubId = extras.getInt(IosBarConfig.EXTRA_WFC_TARGET_SUB_ID, -1),
            carrierLabel = extras.getString(IosBarConfig.EXTRA_WFC_CARRIER_LABEL, "").orEmpty(),
            lastResult = extras.getString(IosBarConfig.EXTRA_WFC_LAST_RESULT, "").orEmpty(),
            wifiConnected = extras.getBoolean(IosBarConfig.EXTRA_WFC_WIFI_CONNECTED, false),
            hasUnregisteredWfcSim = extras.getBoolean(IosBarConfig.EXTRA_WFC_HAS_UNREGISTERED, false),
            synced = true,
            forced = extras.getBoolean(IosBarConfig.EXTRA_WFC_FORCED, false)
        )
        write(context, state)
        return state
    }
}
