package co.sanaa.agent.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class TaskQueue {
    private val deviceActionLock = Mutex()
    /** Short service jobs must not advertise readiness behind long screen work. */
    suspend fun <T> tryWithExclusiveDeviceAction(block: suspend () -> T): T? {
        if (!deviceActionLock.tryLock()) return null
        DeviceActivityMonitor.beginAutomation()
        return try { block() } finally {
            DeviceActivityMonitor.endAutomation()
            deviceActionLock.unlock()
        }
    }
    suspend fun <T> withExclusiveDeviceAction(block: suspend () -> T): T = deviceActionLock.withLock {
        DeviceActivityMonitor.beginAutomation()
        try { block() } finally { DeviceActivityMonitor.endAutomation() }
    }
}
