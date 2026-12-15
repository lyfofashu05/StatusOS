package io.github.xkkabishou.vtios.xposed.ui

import io.github.xkkabishou.vtios.model.NetworkDisplayState

/** 由 IosStatusStateMonitor 在网络变化时更新的视图接口。 */
interface NetworkStateView {
    fun updateState(state: NetworkDisplayState)
}
