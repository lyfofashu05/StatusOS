package io.github.lyfofashu05.statusos.xposed.brightness

import android.app.AndroidAppHelper
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodHook.MethodHookParam
import de.robv.android.xposed.XposedBridge
import io.github.lyfofashu05.statusos.BuildConfig
import io.github.lyfofashu05.statusos.config.HookConfig
import io.github.lyfofashu05.statusos.config.IosBarConfig
import java.lang.reflect.Method

/**
 * 仅在系统服务里接续普通窗口的亮度。保留厂商的退出、亮度学习和设置恢复流程，
 * 在功耗与温控限制之前替换普通显示目标，不往用户设置或自动亮度曲线写值。
 */
internal class VideoBrightnessHook private constructor(private val loader: ClassLoader) {
    private fun type(name: String) = Class.forName(name, false, loader)
    private fun Class<*>.field(name: String) = getDeclaredField(name).apply { isAccessible = true }

    // 先完整核对当前 ROM 的签名。静态方法到真正收到事件时才调用，避免提前初始化传感器。
    private val window = type("com.vivo.sensor.brightness.modules.WindowBrightness")
    private val info = type("com.vivo.sensor.brightness.info.BrightnessInfo")
    private val strategy = type("com.android.server.display.brightness.strategy.VivoAutomaticBrightnessStrategy")
    private val power = type("com.android.server.display.DisplayPowerController")
    private val battery = type("com.android.server.am.BatteryStatsService")
    private val owner = window.field("mForegroundWindowPkg")
    private val controller = window.field("mIsSystemController")
    private val qr = window.field("mIsQRcodeScene")
    private val screen = window.field("mScreenState")
    private val display = strategy.field("mLogicalDisplay")
    private val displayId = display.type.getDeclaredMethod("getDisplayIdLocked").apply { isAccessible = true }
    private val auto = info.getDeclaredMethod("isAutoMode")
    private val camera = info.getDeclaredMethod("isCameraMode")
    private val hdr = info.getDeclaredMethod("getXdrMode")
    private val sunlight = info.getDeclaredMethod("getHBMState")
    private val lux = info.getDeclaredMethod("getCurrentBrightnessLux")
    private val lower = info.getDeclaredMethod("getDownLux")
    private val upper = info.getDeclaredMethod("getUpLux")
    // 播放器保存的是系统亮度设置。传感器内部目标在上一段视频续接期间可能与它不同。
    private val initial = info.getDeclaredMethod("getCurrentBrightFloat")
    private val videoStart = battery.getDeclaredMethod("noteStartVideo", Integer.TYPE)
    private val videoStop = battery.getDeclaredMethod("noteStopVideo", Integer.TYPE)
    private val videoReset = battery.getDeclaredMethod("noteResetVideo")
    private val input = type("com.android.server.wm.PointerEventDispatcher")
        .getDeclaredMethod("onInputEvent", InputEvent::class.java)
    private val request = window.getDeclaredMethod("getOverrideBrightness", Float::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
    private val autoTarget = strategy.getDeclaredMethod("getAutomaticScreenBrightness",
        type("com.android.server.display.brightness.BrightnessEvent"), Boolean::class.javaPrimitiveType)
    private val manualTarget = strategy.getDeclaredMethod("getNonAutomaticScreenBrightness",
        Float::class.javaPrimitiveType, type("android.hardware.display.DisplayManagerInternal\$DisplayPowerRequest"), Integer.TYPE)
    private val screenChange = window.getDeclaredMethod("screenStateChanged", Integer.TYPE)
    private val modeChange = window.getDeclaredMethod("autoModeChange", String::class.java)
    private val slider = window.getDeclaredMethod("updateApplicationProgressBar", Float::class.javaPrimitiveType, String::class.java)
    private val temporary = power.getDeclaredMethod("setTemporaryBrightness", Float::class.javaPrimitiveType)
    private val switchUser = power.getDeclaredMethod("onSwitchUser", Integer.TYPE, Integer.TYPE, Float::class.javaPrimitiveType)

    private val playback = VideoPlayback()
    private val drag = DragTime()
    private val state = BrightnessHandoff()
    private val config by lazy { HookConfig() }
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var primaryUser = true
    private val hooks = mutableListOf<XC_MethodHook.Unhook>()

    private fun register() {
        after(videoStart) { videoEvent(it.args[0] as Int, true) }
        after(videoStop) { videoEvent(it.args[0] as Int, false) }
        after(videoReset) { onQueue { playback.reset(); drag.clear() } }
        after(switchUser) {
            primaryUser = it.args[0] == 0
            cancel("user switch")
            onQueue { playback.reset() }
        }
        before(input) {
            if (playback.active) observeMove(it.args[0] as? MotionEvent)
        }
        before(screenChange) {
            if (it.args[0] != Display.STATE_ON) cancel("display left ON state")
        }
        before(modeChange) { cancel("brightness mode changed") }
        before(temporary) {
            if ((it.args[0] as Float) in 0f..1f) cancel("temporary system adjustment")
        }
        before(slider) {
            val source = it.args[1]
            if (source == IosBarConfig.SYSTEMUI_PACKAGE || source == IosBarConfig.SETTINGS_PACKAGE) {
                cancel("system slider")
            }
        }
        after(autoTarget) { applyTarget(it, true) }
        after(manualTarget) {
            // 窗口、临时亮度与息屏均由更高优先级策略处理。
            if (state.holding && it.args[2] == Display.STATE_ON && (it.args[0] as Float).isNaN() && !auto.flag()) {
                applyTarget(it, false)
            }
        }
        hooks += XposedBridge.hookMethod(request, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) = beforeWindow(param)
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!param.hasThrowable()) afterWindow(param)
            }
        })
    }

    private fun videoEvent(uid: Int, start: Boolean) {
        // 系统按解码器记录播放，不依赖音轨、播放器包名或媒体通知。仅跟踪主用户应用。
        if (!primaryUser || uid !in Process.FIRST_APPLICATION_UID..Process.LAST_APPLICATION_UID) return
        onQueue {
            if (start && primaryUser && config.videoBrightness()) {
                playback.start(uid) {
                    AndroidAppHelper.currentApplication().packageManager.getPackagesForUid(it)?.toSet().orEmpty()
                }
            } else if (!start) {
                playback.stop(uid)
                if (!playback.active) drag.clear()
            }
        }
    }

    private fun observeMove(event: MotionEvent?) {
        if (event == null || !event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> drag.clear()
            MotionEvent.ACTION_MOVE -> if (event.pointerCount == 1) drag.moved(event.downTime, event.eventTime)
        }
    }

    private fun Method.flag(): Boolean = invoke(null) as Boolean
    private fun specialScene() = camera.flag() || hdr.flag() || sunlight.flag()
    private fun band() = LightBand(lux.invoke(null) as Float, lower.invoke(null) as Int, upper.invoke(null) as Int)

    private fun beforeWindow(param: MethodHookParam) {
        if (param.args[1] != true || (!playback.active && !state.tracking)) return
        val obj = param.thisObject
        if (screen.getInt(obj) != Display.STATE_ON || qr.getBoolean(obj) || specialScene()) return
        val name = owner.get(obj) as? String ?: return
        if (!state.tracking) {
            if (!playback.contains(name)) return
            param.setObjectExtra(ENTRY, initial.invoke(null))
        } else {
            param.args[0] = state.request(name, param.args[0] as Float, drag.current(SystemClock.uptimeMillis()))
        }
    }

    private fun afterWindow(param: MethodHookParam) {
        val override = param.args[1] as Boolean
        if (!state.tracking && !(override && (playback.active || state.holding))) return
        val obj = param.thisObject
        if (screen.getInt(obj) != Display.STATE_ON || controller.getBoolean(obj) || qr.getBoolean(obj) ||
            specialScene() || !primaryUser || !config.videoBrightness()) {
            cancel("system or special brightness takeover")
            return
        }
        val automatic = auto.flag()
        if (!override) {
            val value = state.release(automatic, if (automatic) band() else null)
            if (value != null) Log.d(TAG, "Brightness handoff active, auto=$automatic")
            return
        }
        val name = owner.get(obj) as? String ?: ""
        val started = !state.tracking
        val entry = if (started) param.getObjectExtra(ENTRY) as? Float else null
        state.sample(name, playback.contains(name), automatic, param.args[0] as Float,
            param.result as Float, drag.current(SystemClock.uptimeMillis()), entry ?: Float.NaN)
        if (started && state.tracking) Log.d(TAG, "Matched video playback with brightness window")
    }

    private fun applyTarget(param: MethodHookParam, automatic: Boolean) {
        if (!state.holding || displayId.invoke(display.get(param.thisObject)) != Display.DEFAULT_DISPLAY) return
        if (specialScene() || !config.videoBrightness()) {
            cancel("left normal display mode")
            return
        }
        val value = state.target(automatic, param.result as Float, if (automatic) band() else null)
        if (value != null) param.result = value
        else if (!state.holding) Log.d(TAG, "Ambient light or brightness mode changed; returning control to system")
    }

    private fun cancel(reason: String) {
        if (state.holding || state.tracking) Log.d(TAG, "Ending handoff tracking: $reason")
        state.clear()
        drag.clear()
    }

    private fun onQueue(action: () -> Unit) {
        // 电量服务的调用可能来自其他进程，包管理查询放在系统自己的消息队列，避免锁嵌套。
        handler.post {
            runCatching { action() }.onFailure {
                playback.reset()
                cancel("failed to read playback state")
                XposedBridge.log(it)
            }
        }
    }

    private fun after(method: Method, call: (MethodHookParam) -> Unit) {
        hooks += XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (!param.hasThrowable()) call(param)
            }
        })
    }

    private fun before(method: Method, call: (MethodHookParam) -> Unit) {
        hooks += XposedBridge.hookMethod(method, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) = call(param)
        })
    }

    companion object {
        private const val TAG = "StatusOS.Brightness"
        private const val ENTRY = "${IosBarConfig.MODULE_PACKAGE}.windowEntry"

        fun install(loader: ClassLoader) {
            var hook: VideoBrightnessHook? = null
            try {
                hook = VideoBrightnessHook(loader)
                hook.register()
                XposedBridge.log("StatusOS ${BuildConfig.VERSION_NAME}: video brightness continuity loaded")
            } catch (error: Throwable) {
                hook?.hooks?.forEach { it.unhook() }
                XposedBridge.log("StatusOS: failed to hook video brightness continuity; reverted")
                XposedBridge.log(error)
            }
        }
    }
}
