package io.github.lyfofashu05.statusos.ui

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import io.github.lyfofashu05.statusos.R
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.WfcTileVisualState
import io.github.lyfofashu05.statusos.model.WifiCallingTileState
import io.github.lyfofashu05.statusos.xposed.ModuleStatus
import java.lang.ref.WeakReference

/**
 * 磁贴显示实时注册状态。
 * 开启时将未注册的目标卡切至“仅 Wi-Fi”并请求注册，关闭时恢复该卡原有偏好。
 * 长按经 [WifiCallingSettingsProxyActivity] 打开系统设置。
 */
class WifiCallingTileService : TileService() {

    private var receiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastSyncedSeq = 0L

    private val syncWatchdogRunnable = Runnable {
        val current = WifiCallingTileStateStore.read(this)
        if (current.kicking && lastSyncedSeq == syncSequence) {
            Log.w(TAG, "WFC tile watchdog clearing stale kicking state (no SystemUI reply)")
            val cleared = current.copy(kicking = false, kickStage = 0)
            WifiCallingTileStateStore.write(this, cleared)
            renderTile(cleared)
        }
    }

    private val liveStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            if (intent?.action != IosBarConfig.ACTION_WFC_STATUS_CHANGED) return
            val state = WifiCallingTileStateStore.updateFromIntent(context, intent)
            syncSequence++
            mainHandler.removeCallbacks(syncWatchdogRunnable)
            Log.w(TAG, "WFC tile synced(bc): active=${state.active} unreg=${state.hasUnregisteredWfcSim} kicking=${state.kicking} stage=${state.kickStage} subId=${state.targetSubId} carrier=${state.carrierLabel} res=${state.lastResult}")
            renderTile(state)
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        activeInstance = WeakReference(this)
        registerLiveStatusReceiver()
        val cached = WifiCallingTileStateStore.read(this)
        renderTile(cached)
        lastSyncedSeq = syncSequence
        mainHandler.removeCallbacks(syncWatchdogRunnable)
        if (cached.kicking) {
            mainHandler.postDelayed(syncWatchdogRunnable, KICK_SYNC_WATCHDOG_MS)
        }
        sendSystemUiCommand(this, IosBarConfig.ACTION_WFC_STATUS_REQUEST, listening = true)
    }

    override fun onStopListening() {
        mainHandler.removeCallbacks(syncWatchdogRunnable)
        unregisterLiveStatusReceiver()
        if (activeInstance?.get() === this) {
            activeInstance = null
        }
        sendSystemUiCommand(this, IosBarConfig.ACTION_WFC_STATUS_REQUEST, listening = false)
        super.onStopListening()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerLiveStatusReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter(IosBarConfig.ACTION_WFC_STATUS_CHANGED)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(
                    liveStatusReceiver,
                    filter,
                    PERM_MODIFY_PHONE_STATE,
                    null,
                    Context.RECEIVER_EXPORTED
                )
            } else {
                registerReceiver(liveStatusReceiver, filter, PERM_MODIFY_PHONE_STATE, null)
            }
            receiverRegistered = true
        }
    }

    private fun unregisterLiveStatusReceiver() {
        if (!receiverRegistered) return
        receiverRegistered = false
        runCatching { unregisterReceiver(liveStatusReceiver) }
    }

    override fun onClick() {
        super.onClick()
        val current = WifiCallingTileStateStore.read(this)
        val activeModule = ModuleStatus.isModuleActive()
        Log.w(TAG, "WFC tile onClick: activeModule=$activeModule synced=${current.synced} active=${current.active} unreg=${current.hasUnregisteredWfcSim} kicking=${current.kicking} subId=${current.targetSubId}")
        if (!activeModule && !current.synced) {
            openWifiCallingSettings(current.targetSubId)
            return
        }
        if (current.kicking) return
        // 没有已开启 Wi-Fi 通话的卡时打开系统设置。
        if (current.synced && current.targetSubId < 0) {
            openWifiCallingSettings(current.targetSubId)
            return
        }

        // 开启时切换目标卡并请求注册，关闭时恢复原有偏好。
        val enable = !current.forced
        val optimistic = if (enable) {
            current.copy(forced = true, kicking = true, kickStage = 1, lastResult = "")
        } else {
            current.copy(forced = false, lastResult = "")
        }
        WifiCallingTileStateStore.write(this, optimistic)
        renderTile(optimistic)
        lastSyncedSeq = syncSequence
        mainHandler.removeCallbacks(syncWatchdogRunnable)
        if (enable) {
            mainHandler.postDelayed(syncWatchdogRunnable, KICK_SYNC_WATCHDOG_MS)
        }
        sendSystemUiCommand(this, IosBarConfig.ACTION_WFC_FORCE_REQUEST, listening = true, forceEnable = enable)
    }

    private fun renderTile(state: WifiCallingTileState) {
        val tile = qsTile ?: return
        val ui = IosStatusRules.resolveWifiCallingTileUi(state)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_wifi_calling)
        tile.label = ui.label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = ui.subtitle
        }
        tile.contentDescription = "${ui.label}, ${ui.subtitle}"
        tile.state = when (ui.visualState) {
            WfcTileVisualState.ACTIVE,
            WfcTileVisualState.KICKING -> Tile.STATE_ACTIVE
            WfcTileVisualState.INACTIVE,
            WfcTileVisualState.UNAVAILABLE -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openWifiCallingSettings(targetSubId: Int) {
        val intent = WifiCallingSettingsProxyActivity.buildSettingsIntent(this, targetSubId)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            runCatching { startActivityAndCollapse(pi) }
        } else {
            @Suppress("DEPRECATION")
            runCatching { startActivityAndCollapse(intent) }
        }
    }

    companion object {
        private const val TAG = "StatusOS"
        private const val PERM_MODIFY_PHONE_STATE = "android.permission.MODIFY_PHONE_STATE"
        private const val KICK_SYNC_WATCHDOG_MS = 4_000L

        @Volatile
        private var activeInstance: WeakReference<WifiCallingTileService>? = null

        @Volatile
        private var syncSequence: Long = 0L

        @Volatile
        private var replyAppContext: Context? = null

        private val replyMessenger: Messenger by lazy {
            Messenger(
                Handler(Looper.getMainLooper()) { msg: Message ->
                    if (msg.what != IosBarConfig.MSG_WFC_STATUS_CHANGED) return@Handler false
                    val ctx = replyAppContext ?: return@Handler true
                    val state = WifiCallingTileStateStore.updateFromBundle(ctx, msg.data)
                    syncSequence++
                    activeInstance?.get()?.let { svc ->
                        svc.mainHandler.removeCallbacks(svc.syncWatchdogRunnable)
                    }
                    Log.w(
                        TAG,
                        "WFC tile synced(msg): active=${state.active} unreg=${state.hasUnregisteredWfcSim} kicking=${state.kicking} stage=${state.kickStage} subId=${state.targetSubId} carrier=${state.carrierLabel} res=${state.lastResult}"
                    )
                    notifyActiveTile(state)
                    true
                }
            )
        }

        fun notifyActiveTile(state: WifiCallingTileState) {
            val svc = activeInstance?.get() ?: return
            svc.mainExecutor.execute { svc.renderTile(state) }
        }

        fun sendSystemUiCommand(
            context: Context,
            action: String,
            listening: Boolean = true,
            forceEnable: Boolean? = null
        ) {
            val appCtx = context.applicationContext
            replyAppContext = appCtx
            val token = PendingIntent.getBroadcast(
                appCtx,
                0,
                Intent(IosBarConfig.ACTION_WFC_AUTH_TOKEN).setPackage(IosBarConfig.MODULE_PACKAGE),
                PendingIntent.FLAG_IMMUTABLE
            )
            val intent = Intent(action).apply {
                setPackage(IosBarConfig.SYSTEMUI_PACKAGE)
                putExtra(IosBarConfig.EXTRA_CALLER_TOKEN, token)
                putExtra(IosBarConfig.EXTRA_TILE_LISTENING, listening)
                putExtra(IosBarConfig.EXTRA_REPLY_MESSENGER, replyMessenger)
                forceEnable?.let { putExtra(IosBarConfig.EXTRA_WFC_FORCE_ENABLE, it) }
            }
            runCatching { context.sendBroadcast(intent) }
        }
    }
}
