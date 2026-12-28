package io.github.lyfofashu05.statusos.xposed.ui

import io.github.lyfofashu05.statusos.model.NetworkDisplayState

/** 由 IosStatusStateMonitor 在网络变化时更新的视图接口。 */
interface NetworkStateView {
    fun updateState(state: NetworkDisplayState)
}
