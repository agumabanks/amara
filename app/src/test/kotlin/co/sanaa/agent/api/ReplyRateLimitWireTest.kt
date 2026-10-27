package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class ReplyRateLimitWireTest {
    @Test fun realClientPreserves429WaitWithoutSecondRequestOrSleep() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        val memory=AmaraMemory(context)
        val server=MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After","600")
                .setHeader("x-ratelimit-limit-requests", "14400").setHeader("x-ratelimit-remaining-requests", "0")
                .setHeader("x-ratelimit-limit-tokens", "invalid-synthetic-header").setBody("{}"))
            val config=SecureConfig(context,useEncryptedPrefs=false)
            config.groqApiKey="synthetic-test-key"
            config.groqEndpoint=server.url("/v1/chat/completions").toString()
            val sleeps=mutableListOf<Long>()
            val client=GroqClient(config,memory,allowInsecureTestEndpoint=true,sleeper={sleeps.add(it)},clock={1000L})
            try {
                client.completeJson("Synthetic buyer asks a price",null,"synthetic-rate-test",
                    includePrivateDeviceContext=false,deferRateLimited=true)
                fail("Expected rate deferral")
            } catch(e:ModelResponseException) {
                assertEquals(ModelFailureKind.RATE_LIMITED,e.kind)
                assertEquals(600_000L,e.retryAfterMs)
                assertEquals(listOf("HTTP_429"),e.validationErrors)
            }
            assertEquals(1,server.requestCount)
            assertTrue(sleeps.isEmpty())
            val capacity = config.groqCapacityObservation()
            assertEquals(14400L, capacity.getLong("limit_requests_rpd"))
            assertEquals(0L, capacity.getLong("remaining_requests_rpd"))
            assertFalse(capacity.has("limit_tokens_tpm"))
            assertFalse(capacity.toString().contains("synthetic-test-key"))
            val recreated = GroqClient(config, memory, allowInsecureTestEndpoint = true, sleeper = {}, clock={1000L})
            assertTrue((recreated.replyCredentialWaitMs() ?: 0) > 590_000L)
            assertEquals(1, server.requestCount)
            val failures=memory.readableDatabase.rawQuery(
                "SELECT corrective_action FROM brain_failures WHERE correlation_id=?",arrayOf("synthetic-rate-test"))
            failures.use {
                assertTrue(it.moveToFirst())
                assertEquals("DEFER_TO_TASK_QUEUE:RATE_LIMITED",it.getString(0))
                assertFalse(it.moveToNext())
            }
        } finally {
            server.shutdown()
            memory.close()
        }
    }
}
