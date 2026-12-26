package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Local health reads must never contact Groq or export credentials. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GroqRateLimitStatusTest {
    private lateinit var config: SecureConfig
    private var now = 1_000_000L

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        config = SecureConfig(context, useEncryptedPrefs = false)
        config.groqApiKey = ""
        config.groqApiKey2 = ""
        config.groqApiKeys = ""
        config.retainWhatsAppAiConfiguration(JSONObject())
        config.retainGroqCooldowns(emptyMap())
        config.retainWhatsAppGroqCooldowns(emptyMap())
    }

    private fun client() = GroqClient(config, clock = { now })

    @Test fun missingAndPartiallyLimitedPoolsDoNotRaiseTheGlobalAlert() {
        val groq = client()
        assertEquals(false, groq.rateLimitStatus()["allRateLimited"])
        config.groqApiKey = "synthetic-one"
        config.groqApiKey2 = "synthetic-two"
        config.groqApiKeys = "synthetic-one,synthetic-two"
        config.retainGroqCooldowns(mapOf(ModelGateway.sha256Hex("synthetic-one") to now + 120_000L))
        val status = client().rateLimitStatus()
        assertEquals(false, status["allRateLimited"])
        assertEquals(2, status["configuredKeyCount"])
        assertEquals(1, status["rateLimitedKeyCount"])
        assertEquals(0L, status["retryAfterMs"])
    }

    @Test fun restoredExhaustionClearsAtTheEarliestRetryAndAChangedKeyIsImmediatelyCounted() {
        config.groqApiKey = "synthetic-one"
        config.groqApiKey2 = "synthetic-two"
        config.retainGroqCooldowns(mapOf(
            ModelGateway.sha256Hex("synthetic-one") to now + 120_000L,
            ModelGateway.sha256Hex("synthetic-two") to now + 300_000L,
        ))
        val groq = client()
        val expected = mapOf("allRateLimited" to true, "configuredKeyCount" to 2,
            "rateLimitedKeyCount" to 2, "retryAfterMs" to 120_000L)
        repeat(3) { assertEquals(expected, groq.rateLimitStatus()) }
        assertFalse(groq.rateLimitStatus().toString().contains("synthetic"))
        config.groqApiKeys = "synthetic-new"
        assertEquals(false, groq.rateLimitStatus()["allRateLimited"])
        config.groqApiKeys = ""
        assertEquals(expected, groq.rateLimitStatus())
        now += 120_000L
        assertEquals(false, groq.rateLimitStatus()["allRateLimited"])
        assertEquals(1, groq.rateLimitStatus()["rateLimitedKeyCount"])
    }

    @Test fun dedicatedReplyPoolMustAlsoBeExhaustedBeforeTheGlobalAlert() {
        config.groqApiKey = "synthetic-marketing"
        WhatsAppAiRouting(config).save("dedicated", "", emptyList(), "synthetic_dedicated_reply_key")
        config.retainGroqCooldowns(mapOf(ModelGateway.sha256Hex("synthetic-marketing") to now + 120_000L))
        assertEquals(false, client().rateLimitStatus()["allRateLimited"])
        config.retainWhatsAppGroqCooldowns(mapOf(ModelGateway.sha256Hex("synthetic_dedicated_reply_key") to now + 300_000L))
        val status = client().rateLimitStatus()
        assertEquals(true, status["allRateLimited"])
        assertEquals(2, status["configuredKeyCount"])
        assertEquals(120_000L, status["retryAfterMs"])
    }
}
