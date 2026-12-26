package co.sanaa.agent.core.business

import co.sanaa.agent.core.ContentHashing
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BusinessMarketingWorkflowTest {
    private val id="00000000-0000-4000-8000-000000000001"
    private fun context(channel:BusinessMarketingContract.Channel=BusinessMarketingContract.Channel.LINKEDIN):BusinessMarketingContract.Context {
        val facts=JSONObject()
        for((field,value) in mapOf("public_name" to "Village Repairs","category" to "Repair workshop","offerings" to "Bicycle repairs; ask for a quote"))
            facts.put(field,JSONObject().put("value",value).put("source_ref","business-fact-review:$id:9").put("profile_revision",2).put("valid_until",Long.MAX_VALUE))
        val knowledge=JSONObject().put("status","REVIEWED_FOR_DRAFTS_ONLY").put("external_actions_authorized",false)
            .put("business_id",id).put("profile_revision",2).put("facts",facts)
        return BusinessMarketingContract.Context(BusinessMarketingContract.Request(id,2,channel,BusinessMarketingContract.Language.ENGLISH),knowledge,
            BusinessDraftConsent.Scope(id,2,ContentHashing.hash(knowledge.toString()),"https://api.groq.com/openai/v1/chat/completions","synthetic-model"),1)
    }
    private fun result()=JSONObject().put("title","Bicycle repair enquiries").put("body","Ask Village Repairs about bicycle repairs and request a quote.")
        .put("source_fields",JSONArray(listOf("public_name","offerings"))).put("uncertainties",JSONArray(listOf("Availability needs human confirmation")))
    @Test fun publicVoiceIsScopedReviewedSourceNotPublishingOrSpendingAuthority() {
        val original=context();val knowledge=JSONObject(original.knowledge.toString())
        knowledge.getJSONObject("facts").put("brand_voice",JSONObject().put("value","Warm and professional")
            .put("source_ref","business-fact-review:$id:9").put("profile_revision",2).put("valid_until",Long.MAX_VALUE))
        val c=original.copy(knowledge=knowledge,consent=original.consent.copy(factsHash=ContentHashing.hash(knowledge.toString())))
        val prompt=BusinessMarketingContract.prompt(c)
        assertTrue(prompt.contains("Warm and professional"));assertTrue(prompt.contains("only for tone and wording"))
        assertTrue(prompt.contains("No paid campaign, targeting or spend"))
        val generated=result().put("source_fields",JSONArray(listOf("public_name","offerings","brand_voice")))
        val draft=BusinessMarketingContract.validateResult(c,generated)
        assertTrue(draft.getJSONObject("source_evidence").has("brand_voice"));assertFalse(draft.getBoolean("external_actions_authorized"))
        assertThrows(Exception::class.java) { BusinessMarketingContract.validateResult(c,result().put("source_fields",JSONArray(listOf("brand_voice","brand_voice")))) }
        assertThrows(Exception::class.java) { BusinessMarketingContract.validate(c.copy(consent=original.consent)) }
        val changed=JSONObject(knowledge.toString());changed.getJSONObject("facts").getJSONObject("brand_voice").put("value","Other style")
        assertThrows(Exception::class.java) { BusinessMarketingContract.validate(c.copy(knowledge=changed)) }
    }
    @Test fun noConsentMakesZeroModelCallsAndStoresNothing()=runBlocking {
        var calls=0;var saves=0
        val c=context()
        val workflow=BusinessMarketingWorkflow({c},{_,_,_->false},{_,_,_->calls++;result()},{saves++;1L})
        assertThrows(IllegalStateException::class.java) { runBlocking { workflow.generate() } }
        assertEquals(0,calls);assertEquals(0,saves)
    }
    @Test fun reviewedDraftCarriesScopeSourcesAndNoExternalAuthority()=runBlocking {
        val c=context();var saved:JSONObject?=null
        val workflow=BusinessMarketingWorkflow({c},{_,_,_->true},{prompt,_,permit->
            assertTrue(prompt.contains("Organic LinkedIn"));assertFalse(prompt.contains("private customer conversation"))
            assertTrue(permit(c.consent.endpoint,c.consent.model));result()
        },{saved=it;42L})
        val draft=workflow.generate()
        assertEquals("UNREVIEWED_DRAFT",draft.getString("status"));assertEquals(42L,draft.getLong("artifact_revision"))
        assertFalse(draft.getBoolean("external_actions_authorized"));assertFalse(draft.getBoolean("accuracy_verified"))
        assertFalse(draft.getBoolean("language_certified"));assertEquals(id,draft.getString("business_id"))
        assertTrue(saved!!.getJSONObject("source_evidence").has("offerings"))
    }
    @Test fun revokeDuringRequestRejectsRetryAndStaleResult()=runBlocking {
        val c=context();var allowed=true;var saved=false
        val workflow=BusinessMarketingWorkflow({c},{_,_,_->allowed},{_,_,permit->
            assertTrue(permit(c.consent.endpoint,c.consent.model));allowed=false
            assertFalse(permit(c.consent.endpoint,c.consent.model));result()
        },{saved=true;1L})
        assertThrows(IllegalStateException::class.java) { runBlocking { workflow.generate() } };assertFalse(saved)
    }
    @Test fun profileChangeDuringRequestCannotSaveOldResult()=runBlocking {
        var current=context();var saved=false
        val workflow=BusinessMarketingWorkflow({current},{_,_,_->true},{_,_,_->
            current=context().copy(request=context().request.copy(profileRevision=3));result()
        },{saved=true;1L})
        assertThrows(IllegalStateException::class.java) { runBlocking { workflow.generate() } };assertFalse(saved)
    }
    @Test fun untrustedOutputCannotCreateSourcesPermissionsOrUrls() {
        val c=context()
        for(bad in listOf(result().put("source_fields",JSONArray(listOf("customer_secret"))),result().put("send",true),
            result().put("body","Visit https://example.com"),result().put("body","password: hallucination"),
            result().put("uncertainties",JSONArray(listOf("Visit evil.example")))))
            assertThrows(Exception::class.java) { BusinessMarketingContract.validateResult(c,bad) }
    }
    @Test fun channelBriefsDifferAndShortCopyLimitIsEnforced() {
        val briefs=BusinessMarketingContract.Channel.values().map { BusinessMarketingContract.prompt(context(it)) }
        assertEquals(5,briefs.distinct().size)
        assertThrows(IllegalStateException::class.java) {
            BusinessMarketingContract.validateResult(context(BusinessMarketingContract.Channel.X),result().put("body","x".repeat(261)))
        }
    }
    @Test fun expiredOrMissingFactExpiryIsRejectedAtContractBoundary() {
        val original=context()
        fun withExpiry(expiry:Long?):BusinessMarketingContract.Context {
            val knowledge=JSONObject(original.knowledge.toString())
            val fact=knowledge.getJSONObject("facts").getJSONObject("offerings")
            if(expiry==null)fact.remove("valid_until") else fact.put("valid_until",expiry)
            val consent=original.consent.copy(factsHash=ContentHashing.hash(knowledge.toString()))
            return original.copy(knowledge=knowledge,consent=consent)
        }
        BusinessMarketingContract.validate(withExpiry(1001),1000)
        for(expiry in listOf(null,0L,999L,1000L)) {
            val error=assertThrows(IllegalStateException::class.java) { BusinessMarketingContract.validate(withExpiry(expiry),1000) }
            assertEquals("BUSINESS_FACT_EXPIRED",error.message)
        }
    }
    @Test fun factExpiringDuringModelRequestCannotBeSavedOrReturned()=runBlocking {
        val original=context();val knowledge=JSONObject(original.knowledge.toString())
        knowledge.getJSONObject("facts").getJSONObject("offerings").put("valid_until",1001L)
        val c=original.copy(knowledge=knowledge,consent=original.consent.copy(factsHash=ContentHashing.hash(knowledge.toString())))
        var now=1000L;var saved=false
        val workflow=BusinessMarketingWorkflow({c},{_,_,_->true},{_,_,permit->
            assertTrue(permit(c.consent.endpoint,c.consent.model));now=1001L
            assertFalse(permit(c.consent.endpoint,c.consent.model));result()
        },{saved=true;1L},{now})
        val error=assertThrows(IllegalStateException::class.java) { runBlocking { workflow.generate() } }
        assertEquals("STALE_OR_REVOKED_MODEL_RESULT",error.message);assertFalse(saved)
    }
    @Test fun missingSaveAcknowledgementAndModelFailureCannotReturnDone()=runBlocking {
        val c=context()
        for(failModel in listOf(true,false)) {
            val workflow=BusinessMarketingWorkflow({c},{_,_,_->true},{_,_,_->if(failModel)error("synthetic model failure") else result()},{0L})
            assertThrows(IllegalStateException::class.java) { runBlocking { workflow.generate() } }
        }
    }
}
