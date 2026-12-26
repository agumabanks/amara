package co.sanaa.agent.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OwnerStatusCampaignRestartTest {
    private val old=SideEffectTransaction("old-status",CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,"status","hash",null,
        SideEffectState.UNCERTAIN,100,150,"unknown")
    @Test fun freshCampaignRequiresTheExplicitOwnerAcknowledgement() {
        assertTrue(OwnerStatusCampaignRestart.matches(OwnerStatusCampaignRestart.COMMAND))
        for(text in listOf("Check WhatsApp status","Post again","Start fresh WhatsApp Status promotions",
            "Do not "+OwnerStatusCampaignRestart.COMMAND))assertFalse(OwnerStatusCampaignRestart.matches(text))
    }
    @Test fun queuedAcknowledgementCannotExpandToNewEvidence() {
        val approved = JSONArray().put(OwnerBacklogArchive.fingerprint(old))
        assertTrue(OwnerStatusCampaignRestart.sameHolds(approved,listOf(old)))
        assertFalse(OwnerStatusCampaignRestart.sameHolds(null,listOf(old)))
        assertFalse(OwnerStatusCampaignRestart.sameHolds(approved,listOf(old.copy(evidence="changed"))))
        assertFalse(OwnerStatusCampaignRestart.sameHolds(approved,listOf(old,old.copy(idempotencyKey="new"))))
        assertFalse(OwnerStatusCampaignRestart.sameHolds(approved,listOf(old.copy(state=SideEffectState.ACTING))))
        assertTrue(OwnerStatusCampaignRestart.sameHolds(JSONArray(),emptyList()))
    }
    @Test fun commandRetryCannotRetireANewerUncertainPublicationOrAnotherCapability() {
        val record=JSONObject().put("at",200).put("unknown_effects",JSONArray().put(OwnerBacklogArchive.fingerprint(old)))
        val newer=old.copy(idempotencyKey="new",createdAt=250,updatedAt=260)
        assertEquals(listOf(old),OwnerStatusCampaignRestart.retirement(record,listOf(old,newer,
            old.copy(capability=CapabilityIds.REPLY_WHATSAPP),old.copy(state=SideEffectState.ACTING))))
        assertEquals(SideEffectState.UNCERTAIN,old.state)
    }
    @Test fun changedEvidenceAndTransactionsUpdatedAfterAuthorisationRemainHeld() {
        val record=JSONObject().put("at",200).put("unknown_effects",JSONArray().put(OwnerBacklogArchive.fingerprint(old)))
        for(changed in listOf(old.copy(evidence="different"),old.copy(updatedAt=250),old.copy(contentHash="other")))
            assertTrue(OwnerStatusCampaignRestart.retirement(record,listOf(changed)).isEmpty())
    }
}
