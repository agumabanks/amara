package co.sanaa.agent.core.work

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * WG-04: Tests for typed blocker categories and alert throttling.
 */
class WorkBlockersCategoryTest {

    @Test
    fun `classify recovery unresolved reasons`() {
        val category = WorkBlockers.classifyCategory("Group recovery check unresolved; no send attempted")
        assertEquals(WorkBlockers.BlockerCategory.GROUP_RECOVERY_UNRESOLVED, category)
    }

    @Test
    fun `classify uncertain dispatch reasons`() {
        val category = WorkBlockers.classifyCategory("Prior group effect may have been dispatched; review or reconcile its receipt before retry")
        assertEquals(WorkBlockers.BlockerCategory.GROUP_RECOVERY_UNRESOLVED, category)
    }

    @Test
    fun `classify permission unavailable reasons`() {
        val category = WorkBlockers.classifyCategory("Group send permission is unavailable")
        assertEquals(WorkBlockers.BlockerCategory.GROUP_PERMISSION_DENIED, category)
    }

    @Test
    fun `classify recipient unavailable reasons`() {
        val category = WorkBlockers.classifyCategory("Group publication: recipient_unavailable")
        assertEquals(WorkBlockers.BlockerCategory.GROUP_DESTINATION_ERROR, category)
    }

    @Test
    fun `classify terminal unavailable reasons`() {
        val category = WorkBlockers.classifyCategory("Terminal shop verification unavailable after bounded recovery")
        assertEquals(WorkBlockers.BlockerCategory.DEVICE_NOT_READY, category)
    }

    @Test
    fun `classify paused or not due reasons`() {
        val category = WorkBlockers.classifyCategory("Group schedule is paused or not due")
        assertEquals(WorkBlockers.BlockerCategory.POLICY_BLOCKED, category)
    }

    @Test
    fun `classify unknown reasons as generic`() {
        val category = WorkBlockers.classifyCategory("Some completely unknown error")
        assertEquals(WorkBlockers.BlockerCategory.GENERIC, category)
    }

    @Test
    fun `all categories have distinct names`() {
        val categories = WorkBlockers.BlockerCategory.values()
        assertEquals(categories.size, categories.toSet().size)
    }
}
