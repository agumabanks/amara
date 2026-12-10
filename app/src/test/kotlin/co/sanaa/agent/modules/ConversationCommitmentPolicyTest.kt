package co.sanaa.agent.modules
import org.junit.Assert.*
import org.junit.Test
class ConversationCommitmentPolicyTest {
    @Test fun `actual unsupported employment reply is held`() {
        assertNotNull(ConversationCommitmentPolicy.blocker("We have several admin and secretary positions; please share her CV and we’ll review it when you’re back in Uganda."))
        assertNotNull(ConversationCommitmentPolicy.blocker("Secretary positions are available."))
    }
    @Test fun `actual delivery promise and invented confirmations are held`() {
        assertNotNull(ConversationCommitmentPolicy.blocker("Okay, we can have it ready by 11. Please confirm the delivery location."))
        assertNotNull(ConversationCommitmentPolicy.blocker("We will deliver tomorrow morning."))
        assertNotNull(ConversationCommitmentPolicy.blocker("Your booking is confirmed."))
    }
    @Test fun `honest uncertainty and factual descriptions remain usable`() {
        listOf("I can’t guarantee delivery by 11.", "Delivery is not yet confirmed.",
            "The listed price is UGX 95,000; delivery needs confirmation.",
            "Please send a Google Maps pin for the delivery address so I can check the fee.",
            "I don't have a verified vacancy list. What type of work is she looking for?").forEach {
                assertNull(it, ConversationCommitmentPolicy.blocker(it))
            }
    }
    @Test fun `an honest opening sentence cannot excuse a later unsupported promise`() {
        assertNotNull(ConversationCommitmentPolicy.blocker("I cannot confirm a fee yet. We will deliver by 11."))
    }
    @Test fun `quote promises require an actual artifact while requests remain usable`() {
        for (reply in listOf("Great, I'll prepare the quote.", "I’ll send you a quotation.", "We will issue your invoice.")) {
            assertNotNull(reply, ConversationCommitmentPolicy.blocker(reply))
        }
        for (reply in listOf("Would you like a quote?", "Please share the scope for a quote.",
            "The manager needs to confirm the quote.", "I cannot send a quote yet.")) {
            assertNull(reply, ConversationCommitmentPolicy.blocker(reply))
        }
    }

}
