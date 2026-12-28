package io.github.lyfofashu05.statusos.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings

/**
 * 长按磁贴时打开所选 SIM 卡的 Wi-Fi 通话设置，系统缺少该入口时打开无线网络设置。
 */
class WifiCallingSettingsProxyActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val subId = WifiCallingTileStateStore.read(this).targetSubId
        val target = buildSettingsIntent(this, subId)
        runCatching { startActivity(target) }.onFailure {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        finish()
    }

    companion object {
        private const val ACTION_WIFI_CALLING_SETTINGS = "android.settings.WIFI_CALLING_SETTINGS"
        private const val EXTRA_SUB_ID = "android.provider.extra.SUB_ID"

        fun buildSettingsIntent(context: Context, targetSubId: Int): Intent {
            val primary = Intent(ACTION_WIFI_CALLING_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (targetSubId > 0) {
                    putExtra(EXTRA_SUB_ID, targetSubId)
                }
            }
            val resolved = primary.resolveActivity(context.packageManager)
            return if (resolved != null) {
                primary
            } else {
                Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
