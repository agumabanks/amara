package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class WhatsAppAiRoutingTest {
    private fun config()=SecureConfig(ApplicationProvider.getApplicationContext<Context>(),useEncryptedPrefs=false).also {
        it.groqApiKey="synthetic-primary-key-00000001";it.groqApiKey2="synthetic-backup-key-000000002";it.groqApiKeys=""
        it.retainWhatsAppAiConfiguration(JSONObject());it.retainGroqCooldowns(emptyMap());it.retainWhatsAppGroqCooldowns(emptyMap())
    }
    @Test fun reservationRemovesTheSelectedSecretFromMarketingAndStatusNeverDisclosesKeys() {
        val c=config();val r=WhatsAppAiRouting(c);val id=ModelGateway.sha256Hex(c.groqApiKey2)
        r.save("reserved","example/reply-model",listOf(id),null)
        assertEquals(listOf(c.groqApiKey2),r.replyKeys());assertEquals(listOf(c.groqApiKey),r.generalKeys())
        assertEquals("example/reply-model",r.model())
        assertFalse(r.status().toString().contains(c.groqApiKey));assertFalse(r.status().toString().contains(c.groqApiKey2))
        c.groqApiKey2="replacement-general-key-00000000"
        assertTrue(r.replyKeys().isEmpty()) // Do not silently borrow a different credential.
        assertEquals(2,r.generalKeys().size)
    }
    @Test fun dedicatedKeyCannotBeUsedByMarketingEvenIfItWasAlsoInTheGeneralConfiguration() {
        val c=config();val r=WhatsAppAiRouting(c)
        r.save("dedicated","",emptyList(),c.groqApiKey2)
        assertEquals(listOf(c.groqApiKey2),r.replyKeys());assertFalse(c.groqApiKey2 in r.generalKeys())
        r.save("dedicated","",emptyList(),null)
        assertEquals(listOf(c.groqApiKey2),r.replyKeys()) // A blank field retains the encrypted secret.
    }
    @Test fun routingChangesPreserveTheLongestActualProviderWait() {
        val c=config();val id=ModelGateway.sha256Hex(c.groqApiKey2);val now=System.currentTimeMillis()
        c.retainGroqCooldowns(mapOf(id to now+120000));c.retainWhatsAppGroqCooldowns(mapOf(id to now+300000))
        val r=WhatsAppAiRouting(c);r.save("reserved","",listOf(id),null)
        assertEquals(now+300000,c.whatsAppGroqCooldowns()[id]);assertEquals(now+300000,c.groqCooldowns()[id])
        r.save("shared","",emptyList(),null)
        assertEquals(now+300000,c.groqCooldowns()[id])
    }
}
