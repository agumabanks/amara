package co.sanaa.agent.core

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RuntimeQueueStatusTest {
    private val oldWorker = "status-regression-old-task"
    private val queueWorker = RuntimeStatusBus.QUEUE_WORKER_ID
    private val permissionWorker = "permission-accessibility"
    private fun report(worker: String, phase: RuntimePhase, at: Long = 1000L) =
        RuntimeStatusBus.report(WorkStatus(worker, "TikTok", "Scheduled post", phase, 0, 0, 0, updatedAtMillis = at))
    @After fun clear() {
        listOf(oldWorker, queueWorker, permissionWorker).forEach(RuntimeStatusBus::clear)
    }
    @Test fun currentQueueWorkIsVisibleWhileUnrelatedFailureIsRetained() {
        report(oldWorker, RuntimePhase.FAILED); report(queueWorker, RuntimePhase.ACT)
        val chip = RuntimeStatusBus.canonicalChipState(nowMillis = 1000L)
        assertEquals(RuntimePhase.ACT, chip.phase); assertEquals(queueWorker, chip.status?.workerId)
        assertFalse(chip.blocked); assertTrue(RuntimeStatusBus.snapshot().any { it.workerId == oldWorker })
    }
    @Test fun oldAttentionResurfacesWhenQueueRunEnds() {
        report(oldWorker, RuntimePhase.BLOCKED); report(queueWorker, RuntimePhase.ACT)
        RuntimeStatusBus.clear(queueWorker)
        assertEquals(RuntimePhase.BLOCKED, RuntimeStatusBus.canonicalChipState(nowMillis = 1000L).phase)
    }
    @Test fun disconnectedPhoneControlStillDominatesRunningQueue() {
        report(queueWorker, RuntimePhase.ACT); report(permissionWorker, RuntimePhase.BLOCKED)
        assertEquals(permissionWorker, RuntimeStatusBus.canonicalChipState(nowMillis = 1000L).status?.workerId)
    }
    @Test fun staleQueueRunCannotHideUnresolvedAttention() {
        report(oldWorker, RuntimePhase.FAILED); report(queueWorker, RuntimePhase.ACT)
        assertEquals(RuntimePhase.FAILED, RuntimeStatusBus.canonicalChipState(nowMillis = 1000L + RuntimeStatusBus.STALE_AFTER_MS + 1).phase)
    }
    @Test fun unrelatedActiveWorkerDoesNotClearOwnerAttention() {
        report(oldWorker, RuntimePhase.FAILED); report(queueWorker, RuntimePhase.COMPLETE)
        assertEquals(RuntimePhase.FAILED, RuntimeStatusBus.canonicalChipState(nowMillis = 1000L).phase)
    }
}
