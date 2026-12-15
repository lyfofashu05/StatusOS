package io.github.xkkabishou.vtios.xposed

object ModuleStatus {
    @JvmStatic
    fun isModuleActive(): Boolean = false

    @JvmStatic
    fun getActiveVersion(): String = ""
}
