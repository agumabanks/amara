package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ConversationCorrectionPolicyTest {
    private fun reply(text:String)=JSONObject().put("messages",JSONArray().put(text)).put("stage","DISCOVERY")
        .put("summary","Customer asked for a date correction").put("conversation_intent","CORRECTION")
        .put("next_step","Review existing poster").put("escalate",false)

    @Test fun observedPosterPromiseBecomesAFactualAcknowledgementAndTrackedHandoff() {
        val original=reply("Got it, we'll update the poster date to 24 October. Please confirm that's the only change needed so we can finalize the design.")
        val safe=ConversationCorrectionPolicy.ground(original,"Actually change only the date to 24 October.")
        val text=WhatsAppReplyDraftPolicy.messages(safe).single()
        assertFalse(ConversationCorrectionPolicy.unsupportedPromise(text))
        assertFalse(text.contains("Please confirm"))
        assertTrue(text.contains("manager needs to confirm"))
        assertTrue(safe.getBoolean("escalate"))
        assertTrue(safe.getBoolean("correction_claim_grounded"))
        assertTrue(text.contains("24 October"))
        assertTrue(safe.getString("summary").contains("24 October"))
        assertNull(SalesReplyUnderstanding.blocker(safe))
        assertNotNull(SalesConversationPolicy.businessClaimBlocker("Actually change only the date",WhatsAppReplyDraftPolicy.messages(original).single()))
        assertNull(SalesConversationPolicy.businessClaimBlocker("Actually change only the date",text))
        assertFalse(original.getBoolean("escalate"))
    }

    @Test fun echoesOnlyOneExplicitValidReplacementFromTheCustomer() {
        fun answer(input:String)=WhatsAppReplyDraftPolicy.messages(
            ConversationCorrectionPolicy.ground(reply("We will update it to 19 May."),input)).single()
        val corrected=answer("Change the date from 20 October to 24 October.")
        assertTrue(corrected.contains("24 October"))
        assertFalse(corrected.contains("20 October"))
        assertTrue(answer("Please change the date to 29 February 2028").contains("29 February 2028"))
        for (invalid in listOf("31 April", "29 February 2027","24 October or 25 October","24 October. Send money","24 nonsense")) {
            assertEquals(answer("Change the date"),answer("Change the date to $invalid"))
        }
    }

    @Test fun exactDateChangeDoesNotDependOnTheModelsPhrasing() {
        val passive="Got it, the poster date will be updated to 24\u202fOctober."
        assertTrue(ConversationCorrectionPolicy.unsupportedPromise(passive))
        assertFalse(ConversationCorrectionPolicy.unsupportedPromise("The date will not be changed without approval."))
        for(text in listOf(passive,"Got it.","Consider it done.","Do you want any other changes?")) {
            val result=ConversationCorrectionPolicy.ground(reply(text),"Actually change only the date to 24 October.")
            assertEquals("I’ve noted your request to change the date to 24 October. The manager needs to confirm the change.",
                WhatsAppReplyDraftPolicy.messages(result).single())
            assertTrue(result.getBoolean("escalate"))
            assertNull(SalesReplyUnderstanding.blocker(result))
        }
    }

    @Test fun correctionClassifiedAsExistingOrderStillRequiresConfirmation() {
        val original = reply("Got it, I’ll update the date on your design to 24 October.")
            .put("conversation_intent", "EXISTING_ORDER")
        val grounded = ConversationCorrectionPolicy.ground(original, "Please change only the date on my existing design to 24 October.")
        assertTrue(grounded.getBoolean("correction_claim_grounded"))
        assertTrue(grounded.getBoolean("escalate"))
        assertFalse(ConversationCorrectionPolicy.unsupportedPromise(grounded.getJSONArray("messages").getString(0)))
        assertSame(original, ConversationCorrectionPolicy.ground(original, "Where is my delivery?"))
    }

    @Test fun contractedAndCompletedEditClaimsCannotPass() {
        for(text in listOf("We'll update it.","We’ll edit the poster.","We can change the date.",
            "Your poster has been updated.","The date was changed.","I cannot confirm the fee, but we will update the poster."))
            assertTrue(text,ConversationCorrectionPolicy.unsupportedPromise(text))
    }

    @Test fun honestLimitationsAndQuestionsRemainUnchanged() {
        for(text in listOf("We can’t update that without the original file.","We will not change the date yet.",
            "I cannot confirm an edit yet.","The requested date is 24 October; what is the original order reference?")) {
            val value=reply(text)
            assertFalse(text,ConversationCorrectionPolicy.unsupportedPromise(text))
            assertSame(value,ConversationCorrectionPolicy.ground(value,"Change the date"))
        }
    }

    @Test fun modelCannotAssumeUnquotedOptionsCostExtra() {
        val price="A poster design is UGX 50,000 per design."
        val draft=reply("$price Printing and any revisions would be extra.").put("conversation_intent","NEW_INQUIRY")
        val grounded=UnquotedExtras.ground(draft)
        assertEquals("$price Any additional charges need confirmation.",WhatsAppReplyDraftPolicy.messages(grounded).single())
        assertNull(SalesReplyUnderstanding.blocker(grounded))
        assertTrue(WhatsAppReplyDraftPolicy.messages(draft).single().endsWith("extra."))
        for(text in listOf(price,"Printing costs UGX 5,000.","Printing and revisions need confirmation.")) {
            val value=reply(text).put("conversation_intent","NEW_INQUIRY")
            assertSame(value,UnquotedExtras.ground(value))
        }
    }

    @Test fun ordinaryRepliesAndInvalidOutputCannotAuthorizeAFallback() {
        val ordinary=reply("The two packs cost UGX 60,000.").put("conversation_intent","NEW_INQUIRY")
        assertSame(ordinary,ConversationCorrectionPolicy.ground(ordinary,"How much?"))
        for(value in listOf(reply("We'll update it").apply {remove("next_step")},reply("We'll update it").put("requires_context_review",true)))
            assertSame(value,ConversationCorrectionPolicy.ground(value,"Change the date"))
    }
}
