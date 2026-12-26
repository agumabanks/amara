package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppChatContext
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.api.ModelResponseException
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.SecureConfig
import co.sanaa.agent.core.SideEffectLedger
import co.sanaa.agent.core.SideEffectRunner
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.notifications.NotificationReporter
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class ReplyCredentialPreflightTest {
    @Test fun knownCooldownDefersBeforeOpeningOrReadingCustomerChat() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        val memory=AmaraMemory(context)
        val chats=ChatStore(context)
        val server=MockWebServer().apply { start() }
        try {
            val config=SecureConfig(context,useEncryptedPrefs=false).apply {
                groqApiKey="synthetic-key"
                groqApiKey2=""
                groqApiKeys=""
                groqEndpoint=server.url("/v1/chat/completions").toString()
                whatsAppAutomationEnabled=true
                whatsAppInboundEnabled=true
            }
            val groq=GroqClient(config,memory,allowInsecureTestEndpoint=true,sleeper={},clock={1000L})
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After","120").setBody("{}"))
            try { groq.completeJson("synthetic",null,"preflight-setup",deferRateLimited=true);fail("Expected rate limit") }
            catch (expected: ModelResponseException) { assertEquals(120_000L,expected.retryAfterMs) }
            assertEquals(1,server.requestCount)
            var opens=0
            val surface=object:WhatsAppReplyOriginSurface {
                override suspend fun open(identity:String,target:String,incoming:String):Boolean { opens++;return false }
                override fun verified(target:String,incoming:String)=false
                override suspend fun read(target:String,incoming:String):WhatsAppChatContext?=null
            }
            val engine=HumanConversationEngine(config,groq,memory,chats,AccessibilityActions(context),
                SideEffectRunner(SideEffectLedger.from(memory)),NotificationReporter(context),
                shopIdentity={TerminalShopIdentity(12,34,"Synthetic shop",Long.MAX_VALUE,"")},
                originSurface=surface)
            val result=engine.processMessage("Synthetic buyer","Synthetic buyer","Synthetic question",
                inboundWorkKey="synthetic-inbound",conversationIdentity="synthetic-origin",
                expectedShopScope="12:34",trustedWhatsAppNotification=true)
            assertTrue(result is ReplyResult.Failed)
            val failure=result as ReplyResult.Failed
            assertTrue(failure.modelFailure)
            assertTrue(failure.retryAfterMs!! in 110_000L..120_000L)
            assertEquals(0,opens)
            assertEquals(1,server.requestCount)
            assertTrue(memory.allSideEffectTransactions().isEmpty())
            // A deterministic greeting must get as far as exact route proof
            // during the same cooldown, without a second provider request.
            val greeting=engine.processMessage("Synthetic buyer","Synthetic buyer","Hello",
                inboundWorkKey="synthetic-greeting",conversationIdentity="synthetic-origin",
                expectedShopScope="12:34",trustedWhatsAppNotification=true)
            assertTrue(greeting is ReplyResult.Failed)
            assertFalse((greeting as ReplyResult.Failed).modelFailure)
            assertEquals(1,opens)
            assertEquals(1,server.requestCount)
            assertTrue(memory.allSideEffectTransactions().isEmpty())
        } finally {
            server.shutdown();chats.close();memory.close()
        }
    }
}
