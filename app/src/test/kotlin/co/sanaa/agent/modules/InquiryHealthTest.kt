package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class InquiryHealthTest {
    private val now=100_000_000L
    private val row=mapOf("observedAt" to now-86_400_000L,"category" to "GENERIC",
        "id" to "unfinished-whatsapp:"+"a".repeat(64),"failure_class" to "",
        "reason" to "Needs review","task" to "Inquiry","managerReport" to false,"global" to false)

    @Test fun historicalNoticesRemainUnresolvedAndOldProtectedInquiriesAreCounted() {
        val second=row+("id" to "protected-inquiry:"+"1".repeat(64))
        val loop=mapOf("blockers" to listOf(row,second,row+("observedAt" to now)))
        assertEquals(listOf("Inquiry: Needs review","Inquiry: Needs review"),InquiryHealth.retained(loop,now))
        assertEquals(3,loop.getValue("blockers").size)
        assertFalse(InquiryHealth.historical(row,now-1))
    }

    @Test fun ageNeverHidesActiveConditionsOrUnboundCustomerWork() {
        for(change in listOf("managerReport" to true,"global" to true,"failure_class" to "POLICY_BLOCKED",
                "observedAt" to 0L,"observedAt" to now+1,"id" to "unfinished-whatsapp:unassigned",
                "category" to "DEVICE_NOT_READY","id" to "failure:WA_REPLY_INBOUND:"+"2".repeat(64),
                "id" to "device:battery","id" to "priority-handoff:pending"))
            assertFalse(InquiryHealth.historical(row+change,now))
    }
}
