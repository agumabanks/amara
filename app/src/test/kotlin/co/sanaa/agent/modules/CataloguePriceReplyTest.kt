package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class CataloguePriceReplyTest {
    private val catalogue=listOf("Office Chair — UGX 90,000","Dining Chair — UGX 80,000","Logo Design — From UGX 120,000")
    private fun reply(message:String,rows:List<String> = catalogue)=CataloguePriceReply.response(message,rows,ConversationStage.PRESENTING)
    @Test fun exactCatalogueAnswersPassTheFullContextSchemaWithoutModelOrOutagePlaceholders() {
        val response=reply("How much is the office chair?")!!
        assertEquals("Office Chair — UGX 90,000.",WhatsAppReplyDraftPolicy.messages(response).single())
        assertNull(SalesReplyUnderstanding.blocker(response))
        assertFalse(response.optBoolean("requires_context_review"))
        assertFalse(response.optBoolean("escalate"))
        assertEquals("Logo Design — From UGX 120,000.",WhatsAppReplyDraftPolicy.messages(reply("What is the price of logo design?")!!).single())
    }
    @Test fun similarOptionsAskOneQuestionInsteadOfChoosingForTheCustomer() {
        val text=WhatsAppReplyDraftPolicy.messages(reply("What is the chair price?")!!).single()
        assertTrue(text.contains("Office Chair"));assertTrue(text.contains("Dining Chair"))
        assertEquals(1,text.count {it=='?'})
    }
    @Test fun pronounsExtraSpecificationsAndWrongModelsStillNeedConversationUnderstanding() {
        for(text in listOf("How much is it?","How much is the red office chair?","What is the iPhone 13 price?"))
            assertNull(text,reply(text,catalogue+"iPhone 14 — UGX 1,800,000"))
    }
    @Test fun compoundOrderAndFulfilmentQuestionsCannotBeReducedToAPrice() {
        for(text in listOf("How much is the office chair and delivery?","What is the office chair price tomorrow?",
            "Actually change my order","What is the price of my paid order?","How much is the office chair? Is it available?"))assertNull(text,reply(text))
    }
    @Test fun conflictedUnpricedAndInvalidCatalogueRowsNeverSupplyInventedFacts() {
        for(rows in listOf(listOf("Office Chair — UGX 0"),listOf("Office Chair — UGX -2"),
            listOf("Office Chair — UGX 90,000","Office Chair — UGX 80,000"),listOf("Office Chair — ask us")))
            assertNull(reply("How much is the office chair?",rows))
    }
}
