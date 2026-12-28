package io.github.lyfofashu05.statusos.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.lyfofashu05.statusos.config.IosBarConfig

/**
 * 接收系统界面发出的通话状态。
 * 清单通过 MODIFY_PHONE_STATE 限制发送方。
 * 只更新缓存和已绑定的磁贴，避免再次请求监听形成循环。
 */
class WifiCallingStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != IosBarConfig.ACTION_WFC_STATUS_CHANGED) return
        val state = WifiCallingTileStateStore.updateFromIntent(context, intent)
        WifiCallingTileService.notifyActiveTile(state)
    }
}
