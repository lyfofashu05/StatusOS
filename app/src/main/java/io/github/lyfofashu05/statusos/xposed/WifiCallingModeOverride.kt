package io.github.lyfofashu05.statusos.xposed

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.telephony.ims.ImsManager
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers

/**
 * 在磁贴开启时将目标卡临时设为“仅 Wi-Fi”，关闭时恢复原有偏好。
 * 部分高通设备在蜂窝无服务时使用“Wi-Fi 优先”仍无法注册。
 * 按 subId 在系统界面的设备保护存储中保存原值，跨进程重启和 eSIM 切换均可恢复。
 */
internal object WifiCallingModeOverride {

    private const val PREFS_NAME = "statusos_wfc_override"
    /** 对应平台常量 ImsMmTelManager.WIFI_MODE_WIFI_ONLY。 */
    private const val WIFI_MODE_WIFI_ONLY = 0

    /** 只在首次切换时保存 [subId] 的原始偏好，随后启用“仅 Wi-Fi”。 */
    fun apply(context: Context, subId: Int): Boolean {
        val mmTel = mmTel(context, subId) ?: return false
        val prefs = prefs(context)
        if (!prefs.contains(modeKey(subId))) {
            val mode = readInt(mmTel, "getVoWiFiModeSetting") ?: return false
            val roamingMode = readInt(mmTel, "getVoWiFiRoamingModeSetting") ?: return false
            prefs.edit()
                .putInt(modeKey(subId), mode)
                .putInt(roamingKey(subId), roamingMode)
                .commit()
        }
        return writeModes(mmTel, subId, WIFI_MODE_WIFI_ONLY, WIFI_MODE_WIFI_ONLY)
    }

    /** 恢复 [subId] 的原始偏好并移除对应记录。 */
    fun restore(context: Context, subId: Int): Boolean {
        val prefs = prefs(context)
        if (!prefs.contains(modeKey(subId))) return false
        val mmTel = mmTel(context, subId) ?: return false
        val ok = writeModes(
            mmTel,
            subId,
            prefs.getInt(modeKey(subId), WIFI_MODE_WIFI_ONLY),
            prefs.getInt(roamingKey(subId), WIFI_MODE_WIFI_ONLY)
        )
        if (ok) forget(prefs, subId)
        return ok
    }

    /** 在内存缓存中查找首个保存过原始偏好的活动订阅，无需跨进程查询。 */
    fun forcedSubId(context: Context, activeSubIds: Collection<Int>): Int? {
        val prefs = prefs(context)
        return activeSubIds.firstOrNull { prefs.contains(modeKey(it)) }
    }

    /** 如果用户已在别处修改通话偏好，清除旧记录以免随后覆盖用户选择。 */
    fun dropStale(context: Context, activeSubIds: Collection<Int>) {
        val prefs = prefs(context)
        for (subId in activeSubIds) {
            if (!prefs.contains(modeKey(subId))) continue
            val mmTel = mmTel(context, subId) ?: continue
            val current = readInt(mmTel, "getVoWiFiModeSetting") ?: continue
            if (current != WIFI_MODE_WIFI_ONLY) {
                XposedBridge.log("StatusOS: WFC override for subId=$subId changed externally (mode=$current), dropping")
                forget(prefs, subId)
            }
        }
    }

    private fun writeModes(mmTel: Any, subId: Int, mode: Int, roamingMode: Int): Boolean = runCatching {
        XposedHelpers.callMethod(mmTel, "setVoWiFiModeSetting", mode)
        XposedHelpers.callMethod(mmTel, "setVoWiFiRoamingModeSetting", roamingMode)
        XposedBridge.log("StatusOS: WFC mode for subId=$subId -> $mode (roaming $roamingMode)")
    }.onFailure {
        XposedBridge.log("StatusOS: setting WFC mode for subId=$subId failed: $it")
    }.isSuccess

    private fun readInt(mmTel: Any, method: String): Int? =
        runCatching { XposedHelpers.callMethod(mmTel, method) as Int }
            .onFailure { XposedBridge.log("StatusOS: $method failed: $it") }
            .getOrNull()

    @SuppressLint("MissingPermission")
    private fun mmTel(context: Context, subId: Int): Any? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return runCatching {
            context.getSystemService(ImsManager::class.java)?.getImsMmTelManager(subId)
        }.getOrNull()
    }

    private fun forget(prefs: SharedPreferences, subId: Int) {
        prefs.edit().remove(modeKey(subId)).remove(roamingKey(subId)).commit()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun modeKey(subId: Int) = "mode_$subId"
    private fun roamingKey(subId: Int) = "roaming_mode_$subId"
}
