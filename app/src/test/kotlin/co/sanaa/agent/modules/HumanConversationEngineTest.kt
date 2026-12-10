package co.sanaa.agent.modules

import co.sanaa.agent.core.ContentHashing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HumanConversationEngineTest {
    @Test fun sourceKeyUsesInboundWorkKeyWhenProvided() {
        val source = HumanConversationEngine.managerConsultationSource("work-123", "shop:chat", "Hello?")
        assertEquals("work-123", source)
    }

    @Test fun sourceKeyIsStableForSameMessage() {
        val source1 = HumanConversationEngine.managerConsultationSource("", "shop:chat", "Can you deliver?")
        val source2 = HumanConversationEngine.managerConsultationSource("", "shop:chat", "Can you deliver?")
        assertEquals(source1, source2)
    }

    @Test fun sourceKeyDiffersForDifferentMessages() {
        val source1 = HumanConversationEngine.managerConsultationSource("", "shop:chat", "Can you deliver?")
        val source2 = HumanConversationEngine.managerConsultationSource("", "shop:chat", "What is the price?")
        assertNotEquals(source1, source2)
    }

    @Test fun sourceKeyDiffersForDifferentScopes() {
        val source1 = HumanConversationEngine.managerConsultationSource("", "shop:chat1", "Hello?")
        val source2 = HumanConversationEngine.managerConsultationSource("", "shop:chat2", "Hello?")
        assertNotEquals(source1, source2)
    }

    @Test fun sourceKeyUsesContentHashWhenWorkKeyBlank() {
        val expected = "shop:chat:${ContentHashing.hash("Hello?")}"
        val source = HumanConversationEngine.managerConsultationSource("", "shop:chat", "Hello?")
        assertEquals(expected, source)
    }
}
