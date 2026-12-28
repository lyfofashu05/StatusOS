package io.github.lyfofashu05.statusos.config

/** 在各自的宿主进程启动时读取，避免缓存的遮罩和新轮廓错位。 */
data class SurfaceOptions(
    val iosVolume: Boolean,
    val unifiedCorners: Boolean,
    val iosControlCenter: Boolean
) {
    val needsPlugin: Boolean get() = iosVolume || unifiedCorners || iosControlCenter
}

/** 系统应用按需勾选后仅接入 OriginUI 主进程，系统框架和插件独立进程不参与。 */
internal object CornerScope {
    fun accepts(packageName: String, processName: String, systemApp: Boolean, firstApp: Boolean): Boolean {
        if (packageName != processName) return false
        return when (packageName) {
            IosBarConfig.LAUNCHER_PACKAGE, IosBarConfig.SETTINGS_PACKAGE -> true
            "android", "com.vivo.systemuiplugin", IosBarConfig.MODULE_PACKAGE, IosBarConfig.SYSTEMUI_PACKAGE -> false
            else -> systemApp && firstApp
        }
    }
}
