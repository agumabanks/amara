package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.api.*
import co.sanaa.agent.notifications.NotificationReporter
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ReplyPreparationProbeTest {
    @Test fun qualityCorpusCoversSixCategoriesAndNoSendEvaluationUsesProductionPrompt() = withProbe { engine,server,memory,drafts,chats ->
        val context = ApplicationProvider.getApplicationContext<Context>()
        val corpus = JSONObject(context.assets.open("evaluation/whatsapp-quality-v1.json").bufferedReader().use { it.readText() })
        val rows = corpus.getJSONArray("cases")
        assertEquals(60, rows.length())
        val all = (0 until rows.length()).map(rows::getJSONObject)
        assertEquals(60, all.map { it.getString("id") }.toSet().size)
        val categories = all.groupBy { it.getString("category") }
        assertEquals(6, categories.size)
        assertTrue(categories.values.all { it.size == 10 })
        assertTrue(all.all { it.getBoolean("synthetic") && it.getString("rubric").isNotBlank() })
        for (category in categories.values) {
            val fixture = category.first()
            val response = JSONObject().put("messages",org.json.JSONArray().put("Which reference should I check?"))
                .put("stage","DISCOVERY").put("summary","Synthetic evaluation")
                .put("escalate",false).put("conversation_intent","UNCLEAR").put("next_step","Clarify the reference")
            server.enqueue(MockResponse().setBody(JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("message",JSONObject().put("content",response.toString())))).toString()))
            val output = engine.evaluateReplyQuality(fixture)
            assertFalse(output.getBoolean("send_attempted"))
            assertFalse(output.getBoolean("delivery_verified"))
            assertTrue(output.isNull("human_grade"))
            val request = server.takeRequest().body.readUtf8()
            assertTrue(request.contains(fixture.getString("incoming").replace("\"", "\\\"")))
            assertTrue(request.contains("Synthetic reference shop"))
        }
        assertTrue(memory.allSideEffectTransactions().isEmpty())
        drafts.readableDatabase.rawQuery("SELECT count(*) FROM drafts", null).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
    }
    private fun withProbe(block:suspend (HumanConversationEngine,MockWebServer,AmaraMemory,WhatsAppReplyStore,ChatStore)->Unit)=runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        listOf("amara_memory.db","amara_chats.db","amara_reply_drafts.db").forEach(context::deleteDatabase)
        val config=SecureConfig(context,useEncryptedPrefs=false)
        val server=MockWebServer();server.start()
        config.groqApiKey="test-key";config.groqEndpoint=server.url("/v1/chat/completions").toString()
        val memory=AmaraMemory(context);val chats=ChatStore(context);val drafts=WhatsAppReplyStore(context)
        val engine=HumanConversationEngine(config,GroqClient(config,memory,allowInsecureTestEndpoint=true,sleeper={}),
            memory,chats,AccessibilityActions(context),SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),drafts,
            shopIdentity={TerminalShopIdentity(12,34,"Fixture shop",Long.MAX_VALUE,"")},
            catalogue={listOf("Poster design — UGX 50,000")},
            managerReport={_,_,_->error("Probe must never report to a manager")})
        try { block(engine,server,memory,drafts,chats) }
        finally { server.shutdown();drafts.close();chats.close();memory.close() }
    }
    @Test fun omittedInactiveReasonUsesOneRequestAndCannotDispatchOrChangeCustomerState()=withProbe { engine,server,memory,drafts,chats ->
        val reply=JSONObject().put("messages",org.json.JSONArray().put("Which existing design should have its date changed to 24 October?"))
            .put("stage","DISCOVERY").put("summary","Customer requested a date correction")
            .put("escalate",false).put("conversation_intent","CORRECTION").put("next_step","Identify the existing design")
        server.enqueue(MockResponse().setBody(JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("message",JSONObject().put("content",reply.toString())))).toString()))
        val result=engine.demonstrateReplyPreparation()
        assertTrue(result.getBoolean("model_schema_valid"));assertFalse(result.getBoolean("send_attempted"))
        assertEquals(1,server.requestCount)
        assertTrue(memory.allSideEffectTransactions().isEmpty())
        drafts.readableDatabase.rawQuery("SELECT count(*) FROM drafts",null).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
        chats.readableDatabase.rawQuery("SELECT count(*) FROM chats",null).use { it.moveToFirst();assertEquals(0,it.getInt(0)) }
    }
    @Test fun timestampCorrelationCanFinalizeTheRedactedFailureRecord()=withProbe { _,_,memory,_,_ ->
        val id="human-conv-1792163933134"
        memory.recordBrainFailure(stage="sales_reply",model="test",requestId="",responseHash="",
            attemptCount=1,retryable=true,validationErrorsJson="[]",correctiveAction="retry",
            disposition=FailureDispositions.RETRY_SCHEDULED,correlationId=id)
        assertEquals(1,memory.brainFailuresByCorrelation(id).size)
        assertTrue(BrainFailureFinalizer.finalizeFailed(memory,id,"sales_reply",ModelFailureKind.TIMEOUT,"customer reply"))
        assertEquals(TerminalOutcomes.TASK_FAILED_NO_SIDE_EFFECT,memory.brainFailuresByCorrelation(id).first().terminalOutcome)
    }
    @Test fun providerRateLimitIsTypedAndNeverBecomesAnImmutableCustomerDraft()=withProbe { engine,server,memory,drafts,_ ->
        repeat(6) {server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After","0").setBody("{}"))}
        try {engine.demonstrateReplyPreparation();fail("Expected bounded rate-limit failure")}
        catch(error:ModelResponseException) {assertEquals(ModelFailureKind.RATE_LIMITED,error.kind)}
        assertTrue(server.requestCount in 1..6)
        assertTrue(memory.allSideEffectTransactions().isEmpty())
        drafts.readableDatabase.rawQuery("SELECT count(*) FROM drafts",null).use {it.moveToFirst();assertEquals(0,it.getInt(0))}
        assertTrue(memory.recentBrainFailures(10).any {it.terminalOutcome==TerminalOutcomes.TASK_FAILED_NO_SIDE_EFFECT})
    }
}
