package io.github.lyfofashu05.statusos.xposed

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.telephony.TelephonyManager
import android.telephony.ims.ImsManager
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import io.github.lyfofashu05.statusos.config.IosBarConfig
import io.github.lyfofashu05.statusos.model.IosStatusRules
import io.github.lyfofashu05.statusos.model.NetworkDisplayState
import io.github.lyfofashu05.statusos.model.SimSignalState
import io.github.lyfofashu05.statusos.model.WifiCallingMode
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 仅为一张已开启 Wi-Fi 通话的卡发起注册，保留飞行模式、Wi-Fi 和默认卡设置。
 * 先切换至“仅 Wi-Fi”并等待 20 秒。
 * 仍未注册且没有通话时，重新开启该卡的 VoWiFi 并重置对应卡槽的 IMS，再等待最多 15 秒。
 */
internal object WifiCallingKickController {

    private val kicking = AtomicBoolean(false)

    @Volatile
    var currentStage: Int = 0
        private set

    @Volatile
    var kickingTargetSubId: Int = -1
        private set

    @Volatile
    var kickingTargetCarrier: String = ""
        private set

    @Volatile
    var lastResult: String = ""
        private set

    private val workerThread by lazy {
        HandlerThread("StatusOS-WfcKick").apply { start() }
    }
    private val workerHandler by lazy { Handler(workerThread.looper) }

    fun isKicking(): Boolean = kicking.get()

    fun clearLastResult() {
        lastResult = ""
    }

    @Suppress("DEPRECATION")
    fun isAuthorizedCaller(intent: Intent?): Boolean {
        if (intent == null) return false
        val token = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(IosBarConfig.EXTRA_CALLER_TOKEN, PendingIntent::class.java)
        } else {
            intent.getParcelableExtra(IosBarConfig.EXTRA_CALLER_TOKEN)
        }
        return token?.creatorPackage == IosBarConfig.MODULE_PACKAGE
    }

    @SuppressLint("MissingPermission")
    fun queryWfcEnabledSubIds(context: Context, subIds: Collection<Int>): Set<Int> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || subIds.isEmpty()) return emptySet()
        val imsManager = runCatching { context.getSystemService(ImsManager::class.java) }.getOrNull()
            ?: return emptySet()
        val enabled = HashSet<Int>(subIds.size)
        for (subId in subIds) {
            val isOn = runCatching {
                imsManager.getImsMmTelManager(subId).isVoWiFiSettingEnabled
            }.getOrDefault(false)
            if (isOn) enabled.add(subId)
        }
        return enabled
    }

    fun startKick(
        context: Context,
        targetSim: SimSignalState,
        stateProvider: () -> NetworkDisplayState,
        onStateChanged: () -> Unit,
        onPollFallback: (() -> Unit)? = null
    ) {
        if (!kicking.compareAndSet(false, true)) return
        kickingTargetSubId = targetSim.subId
        kickingTargetCarrier = targetSim.homeCarrierName
            .ifBlank { IosStatusRules.stripWifiCallingSuffix(targetSim.carrierName) }
        lastResult = ""
        currentStage = 1
        onStateChanged()

        workerHandler.post {
            try {
                runKickSequence(context, targetSim, stateProvider, onStateChanged, onPollFallback)
            } catch (t: Throwable) {
                XposedBridge.log("StatusOS: WFC kick failed: $t")
                lastResult = "Failed to enable"
            } finally {
                currentStage = 0
                kicking.set(false)
                kickingTargetSubId = -1
                kickingTargetCarrier = ""
                onStateChanged()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun runKickSequence(
        context: Context,
        targetSim: SimSignalState,
        stateProvider: () -> NetworkDisplayState,
        onStateChanged: () -> Unit,
        onPollFallback: (() -> Unit)?
    ) {
        val subId = targetSim.subId
        val slotIndex = targetSim.slotIndex
        XposedBridge.log("StatusOS: WFC kick stage 1 start (subId=$subId, slot=$slotIndex)")

        // Try "Wi-Fi Only" first so the modem registers over IWLAN while cellular is on.
        if (!WifiCallingModeOverride.apply(context, subId)) {
            lastResult = "Failed to enable"
            return
        }
        if (waitForWifiCalling(subId, stateProvider, STAGE1_WAIT_MS, onPollFallback)) {
            XposedBridge.log("StatusOS: WFC kick succeeded in stage 1 (subId=$subId)")
            lastResult = ""
            return
        }

        // Toggling VoWiFi and resetting IMS may drop an active call; check call state first.
        if (!isVoiceCallIdle(context)) {
            XposedBridge.log("StatusOS: Skipping WFC stage 2 IMS reset during active voice call")
            lastResult = "Skipped during active call"
            return
        }

        currentStage = 2
        onStateChanged()
        XposedBridge.log("StatusOS: WFC kick stage 2 IMS reset start (subId=$subId, slot=$slotIndex)")
        toggleVoWiFiSetting(context, subId)
        resetImsForSlot(context, slotIndex)

        if (waitForWifiCalling(subId, stateProvider, STAGE2_WAIT_MS, onPollFallback)) {
            XposedBridge.log("StatusOS: WFC kick succeeded in stage 2 (subId=$subId)")
            lastResult = ""
            return
        }

        XposedBridge.log("StatusOS: WFC kick finished without IWLAN registration (subId=$subId)")
        lastResult = "Not registered"
    }

    @SuppressLint("MissingPermission")
    private fun toggleVoWiFiSetting(context: Context, subId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val imsManager = runCatching { context.getSystemService(ImsManager::class.java) }.getOrNull() ?: return
        val mmTel = runCatching { imsManager.getImsMmTelManager(subId) }.getOrNull() ?: return
        runCatching {
            XposedHelpers.callMethod(mmTel, "setVoWiFiSettingEnabled", false)
        }.onFailure { XposedBridge.log("StatusOS: setVoWiFiSettingEnabled(false) failed: $it") }

        sleepQuietly(TOGGLE_OFF_HOLD_MS)

        runCatching {
            XposedHelpers.callMethod(mmTel, "setVoWiFiSettingEnabled", true)
        }.onFailure { XposedBridge.log("StatusOS: setVoWiFiSettingEnabled(true) failed: $it") }

        runCatching {
            XposedHelpers.callMethod(mmTel, "setVoWiFiRoamingSettingEnabled", true)
        }
        // 等待电话服务写入重新启用的 VoWiFi 状态后再重置 IMS。
        sleepQuietly(POST_TOGGLE_SETTLE_MS)
    }

    @SuppressLint("MissingPermission")
    private fun resetImsForSlot(context: Context, slotIndex: Int) {
        if (slotIndex < 0) return
        val tm = runCatching { context.getSystemService(TelephonyManager::class.java) }.getOrNull() ?: return
        runCatching {
            XposedHelpers.callMethod(tm, "resetIms", slotIndex)
        }.onFailure { XposedBridge.log("StatusOS: TelephonyManager.resetIms($slotIndex) failed: $it") }
    }

    @SuppressLint("MissingPermission")
    private fun isVoiceCallIdle(context: Context): Boolean {
        val tm = runCatching { context.getSystemService(TelephonyManager::class.java) }.getOrNull() ?: return true
        return runCatching {
            @Suppress("DEPRECATION")
            tm.callState == TelephonyManager.CALL_STATE_IDLE
        }.getOrDefault(true)
    }

    private fun waitForWifiCalling(
        subId: Int,
        stateProvider: () -> NetworkDisplayState,
        timeoutMs: Long,
        onPollFallback: (() -> Unit)?
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var polls = 0
        while (System.currentTimeMillis() < deadline) {
            val sim = stateProvider().sims.firstOrNull { it.subId == subId }
            if (sim != null && sim.wifiCallingMode != WifiCallingMode.NONE) {
                return true
            }
            if (polls > 0 && polls % FALLBACK_POLL_STRIDE == 0) {
                runCatching { onPollFallback?.invoke() }
                val refreshed = stateProvider().sims.firstOrNull { it.subId == subId }
                if (refreshed != null && refreshed.wifiCallingMode != WifiCallingMode.NONE) {
                    return true
                }
            }
            polls++
            sleepQuietly(POLL_INTERVAL_MS)
        }
        runCatching { onPollFallback?.invoke() }
        val finalSim = stateProvider().sims.firstOrNull { it.subId == subId }
        return finalSim != null && finalSim.wifiCallingMode != WifiCallingMode.NONE
    }

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private const val TOGGLE_OFF_HOLD_MS = 700L
    private const val POST_TOGGLE_SETTLE_MS = 350L
    private const val STAGE1_WAIT_MS = 20_000L
    private const val STAGE2_WAIT_MS = 15_000L
    private const val POLL_INTERVAL_MS = 500L
    private const val FALLBACK_POLL_STRIDE = 4
}
