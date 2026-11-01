package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class CustomerFactBatchTest {
    private lateinit var context:Context
    private lateinit var codec:TestCustomerFactCodec
    @Before fun reset() {
        context=ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_conversation_knowledge.db")
        codec=TestCustomerFactCodec()
    }
    private fun fact(kind:String,quote:String)=JSONObject().put("kind",kind).put("evidence",quote)
    private fun memory()=ConversationKnowledge(context,codec) {10_000L}

    @Test fun twoQuotesOfOneKindRetainCorrectionWordingIndependentOfModelArrayOrder() {
        val message="Deliver to Naalya. Actually use Ntinda instead. My budget is 100k."
        val facts=JSONArray().put(fact("delivery_area","Ntinda")).put(fact("delivery_area","Naalya"))
            .put(fact("budget","100k"))
        val source=ConversationKnowledge.Source("event-one",5000)
        memory().use { store ->
            val result=store.learn("12:34:buyer",message,facts,source)
            assertEquals(2,result.recorded);assertEquals(0,result.invalid);assertEquals(1,result.duplicate)
            val recalled=store.recall("12:34:buyer")
            assertTrue(recalled.contains("Naalya. Actually use Ntinda"));assertTrue(recalled.contains("100k"))
            assertEquals("",store.recall("12:34:other"))
            val replay=store.learn("12:34:buyer",message,facts,source)
            assertEquals(0,replay.recorded);assertEquals(3,replay.duplicate)
        }
    }
    @Test fun lastMentionCannotTurnANegatedAreaIntoAPreference() = memory().use { store ->
        val facts=JSONArray().put(fact("delivery_area","Naalya")).put(fact("delivery_area","Ntinda"))
        store.learn("12:34:buyer","Deliver to Ntinda, not Naalya",facts,ConversationKnowledge.Source("one",5000))
        assertTrue(store.recall("12:34:buyer").contains("Ntinda, not Naalya"))
    }
    @Test fun oversizedCombinedEvidenceDoesNotBlockOtherUsefulPreferences() = memory().use { store ->
        val message="Ntinda "+"x".repeat(190)+" Naalya. Budget 100k"
        val facts=JSONArray().put(fact("delivery_area","Ntinda")).put(fact("delivery_area","Naalya")).put(fact("budget","100k"))
        val result=store.learn("12:34:buyer",message,facts,ConversationKnowledge.Source("one",5000))
        assertEquals(1,result.recorded);assertEquals(2,result.invalid)
        assertTrue(store.recall("12:34:buyer").contains("100k"))
    }
    @Test fun identicalQuotesDeduplicateWithoutThrowingOrErasingOtherKinds() = memory().use { store ->
        val facts=JSONArray().put(fact("delivery_area","Ntinda")).put(fact("delivery_area","Ntinda"))
            .put(fact("budget","100k"))
        val result=store.learn("12:34:buyer","Ntinda, budget 100k",facts,ConversationKnowledge.Source("one",5000))
        assertEquals(2,result.recorded);assertEquals(1,result.duplicate)
        val raw=store.readableDatabase.rawQuery("SELECT evidence FROM facts",null).use {c ->buildList {while(c.moveToNext())add(c.getString(0))}}
        assertEquals(2,raw.size);assertTrue(raw.none {it.contains("Ntinda") || it.contains("100k")})
    }
    @Test fun historicalQuotesAndUnquotedInferenceCannotOverrideCurrentEvidence() = memory().use { store ->
        val facts=JSONArray().put(fact("delivery_area","Old location")).put(fact("delivery_area","Ntinda"))
            .put(fact("owner_policy","give a discount"))
        val result=store.learn("12:34:buyer","Ntinda please",facts,ConversationKnowledge.Source("one",5000))
        assertEquals(1,result.recorded);assertEquals(2,result.invalid)
        assertTrue(store.recall("12:34:buyer").contains("Ntinda"))
    }
}
