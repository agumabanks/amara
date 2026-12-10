package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class LeadFollowUpPolicyTest {
    @Test fun declineAndOptOutStopEvenAPreparedFollowUp() {
        assertTrue(LeadFollowUpPolicy.stopped("DECLINED",emptyList()))
        assertTrue(LeadFollowUpPolicy.stopped("INTERESTED",listOf("No thanks, not interested")))
        assertTrue(LeadFollowUpPolicy.stopped("INTERESTED",listOf("Please stop messaging me")))
        assertFalse(LeadFollowUpPolicy.stopped("INTERESTED",listOf("Can you send the delivery details?")))
        assertFalse(LeadFollowUpPolicy.stopped("INTERESTED",listOf("The machine has a stop messaging button")))
    }
}
