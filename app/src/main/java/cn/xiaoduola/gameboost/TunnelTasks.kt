package cn.xiaoduola.gameboost

import java.util.function.LongSupplier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Work owned by one VpnService instance. */
internal class TunnelTasks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun execute(task: Runnable) {
        scope.launch { task.run() }
    }

    fun repeat(task: LongSupplier) {
        scope.launch {
            while (isActive) {
                val interval = task.asLong
                if (interval <= 0) break
                delay(interval)
            }
        }
    }

    fun close() = scope.cancel()
}
