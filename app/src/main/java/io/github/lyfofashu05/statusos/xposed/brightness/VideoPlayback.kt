package io.github.lyfofashu05.statusos.xposed.brightness

/** 同一应用可能同时解码预览和正片。最后一路结束后才移除归属。 */
internal class VideoPlayback {
    private data class Decoder(val packages: Set<String>, var count: Int)
    private val decoders = mutableMapOf<Int, Decoder>()

    // 显示与输入线程只读不可变快照。包名解析与计数全部留在消息队列。
    @Volatile private var owners: Set<String> = emptySet()
    val active: Boolean get() = owners.isNotEmpty()

    fun contains(owner: String): Boolean = owner in owners

    fun start(uid: Int, resolve: (Int) -> Set<String>) {
        val current = decoders[uid]
        if (current != null) {
            current.count++
            return
        }
        val names = resolve(uid)
        if (names.isEmpty()) return
        decoders[uid] = Decoder(names, 1)
        owners = owners + names
    }

    fun stop(uid: Int) {
        val current = decoders[uid] ?: return
        if (--current.count == 0) {
            decoders.remove(uid)
            owners = decoders.values.flatMapTo(mutableSetOf()) { it.packages }
        }
    }

    fun reset() {
        decoders.clear()
        owners = emptySet()
    }
}
