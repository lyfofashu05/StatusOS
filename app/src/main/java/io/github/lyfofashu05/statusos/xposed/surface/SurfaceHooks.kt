package io.github.lyfofashu05.statusos.xposed.surface

import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import java.lang.reflect.Method

/** 各入口分开安装。ROM 改名时报告具体入口和异常，其他独立组件继续使用原有实现。 */
internal inline fun installPart(label: String, install: () -> Unit) {
    runCatching { install() }
        .onSuccess {
            android.util.Log.i("StatusOS", "$label hooked")
            XposedBridge.log("StatusOS: $label hooked")
        }
        .onFailure {
            android.util.Log.e("StatusOS", "failed to hook $label", it)
            XposedBridge.log("StatusOS: failed to hook $label")
            XposedBridge.log(it)
        }
}

/** 只在实际命中时记录首个值。返回空值表示宿主明确要求保留自定义轮廓。 */
internal fun Method.radius(label: String = name, resolve: (XC_MethodHook.MethodHookParam) -> Number?) {
    check(returnType == Integer.TYPE || returnType == java.lang.Float.TYPE) { "Unexpected corner return type: $this" }
    XposedBridge.hookMethod(this, object : XC_MethodHook() {
        private var reported = false

        override fun afterHookedMethod(param: MethodHookParam) {
            if (param.hasThrowable()) return
            val next = resolve(param) ?: return
            if (!reported) {
                XposedBridge.log("StatusOS: corner $label ${param.result} → $next")
                reported = true
            }
            param.result = next
        }
    })
}
