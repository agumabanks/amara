package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class GroqPublicContextTest {
    @Test fun ownAdNotificationPathExplicitlyExcludesPrivateDeviceContext() {
        val path="src/main/kotlin/co/sanaa/agent/modules/TikTokNotificationReview.kt"
        val file=listOf(java.io.File(path),java.io.File("app/$path")).first { it.exists() }
        val source=file.readText()
        assertTrue(source.contains("completeJson(prompt,SCHEMA,\"tiktok-notification-\$id\",includePrivateDeviceContext=false)"))
        assertTrue(source.contains("\"shop_scope\" to shopScope"))
        assertTrue(source.contains("TikTokNotificationBinding.matches"))
    }
    @Test fun publicPromptDoesNotLoadPrivateDeviceGuidance() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val client=GroqClient(SecureConfig(context,useEncryptedPrefs=false))
        var calls=0
        client.setRuntimeContextProvider { calls++;"PRIVATE_OLD_SHOP_CONTEXT" }
        val prompt=client.systemPrompt(jsonMode=true,includePrivateDeviceContext=false)
        assertEquals(0,calls)
        assertFalse(prompt.contains("PRIVATE_OLD_SHOP_CONTEXT"))
        assertTrue(prompt.contains("shop-bound catalogue"))
        assertTrue(prompt.contains("Never invent product facts"))
    }
    @Test fun privateManagerPathRetainsOwnerGuidance() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val client=GroqClient(SecureConfig(context,useEncryptedPrefs=false))
        client.setRuntimeContextProvider { "PRIVATE_MANAGER_GUIDANCE" }
        assertTrue(client.systemPrompt(jsonMode=true).contains("PRIVATE_MANAGER_GUIDANCE"))
    }
}
