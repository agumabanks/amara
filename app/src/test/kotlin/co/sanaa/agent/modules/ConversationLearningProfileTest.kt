package co.sanaa.agent.modules

import co.sanaa.agent.core.ChatStore
import org.junit.Assert.*
import org.junit.Test

class ConversationLearningProfileTest {
    private val now=1_800_000_000_000L
    private fun turn(id:String,text:String="yes please send it",at:Long=now,provenance:String=ChatStore.PROVENANCE_NOTIFICATION,direction:String="received")=
        ConversationLearningProfile.Turn(id,text,at,provenance,direction)
    @Test fun onlyExplicitVerifiedMonitoredUniqueOwnerContactsSupplyVoice() {
        val owner=co.sanaa.agent.core.DirectoryEntry("owner","Owner","+256700000001",emptySet(),false,
            co.sanaa.agent.core.EntrySource.WHATSAPP,now,co.sanaa.agent.core.Ambiguity.UNIQUE,
            co.sanaa.agent.core.Classification.OWNER,co.sanaa.agent.core.CommercialConsent.UNKNOWN,
            mapOf(co.sanaa.agent.core.Operation.MONITOR to co.sanaa.agent.core.Permission.ALLOW),"verified",null)
        val entries=listOf(owner,owner.copy(id="customer",classification=co.sanaa.agent.core.Classification.CUSTOMER),
            owner.copy(id="group",isGroup=true),owner.copy(id="revoked",revocationEvidence="owner revoked"),
            owner.copy(id="unknown",lastVerifiedAt=null),owner.copy(id="unmonitored",permissions=emptyMap()))
        assertEquals(listOf("owner"),ConversationLearningProfile.ownerSources(entries).map {it.id})
    }
    @Test fun noOwnerVoiceFromAssistantLegacyDuplicatesOrUnverifiedSamples() {
        val rows=listOf(turn("a"),turn("a"),turn("b"),turn("c",provenance=ChatStore.PROVENANCE_LEGACY),
            turn("d",direction="sent"),turn("e",at=now+1),turn("f",at=now-91L*86400000))
        assertEquals("",ConversationLearningProfile.ownerVoice(rows,now))
    }
    @Test fun voiceIsBoundedMeasurementsWithoutPrivateWording() {
        val rows=listOf(turn("a","please send the PRIVATEPROJECT"),turn("b","yes let me know"),turn("c","thanks for checking"))
        val voice=ConversationLearningProfile.ownerVoice(rows,now)
        assertTrue(voice.contains("concise"));assertTrue(voice.contains("3 distinct"))
        assertFalse(voice.contains("PRIVATEPROJECT"));assertFalse(voice.contains("please send"))
        assertTrue(voice.contains("remain Amara"));assertTrue(voice.length<1800)
    }
    @Test fun sensitiveAndInstructionSamplesDoNotFeedOwnerProfile() {
        val rows=listOf(turn("a","my password is private"),turn("b","the otp is 123456"),turn("c","thanks for checking"))
        assertEquals("",ConversationLearningProfile.ownerVoice(rows,now))
    }
    @Test fun correctionsAndIdentityAreObservationsNotVerifiedErrors() {
        assertEquals(setOf("explicit_correction"),ConversationLearningProfile.signals("Actually I meant the blue one instead"))
        assertEquals(setOf("identity_question"),ConversationLearningProfile.signals("Who am I talking to?"))
        assertTrue(ConversationLearningProfile.signals("Can you send the price?").isEmpty())
        val guidance=ConversationLearningProfile.threadGuidance(listOf(turn("a","I meant blue instead of red")),now)
        assertTrue(guidance.contains("newest explicit value"));assertFalse(guidance.contains("blue"))
    }
}
