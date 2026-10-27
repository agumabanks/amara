package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class GroqBusinessDraftPermitTest {
    private fun config(server:MockWebServer):SecureConfig {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("sanaa_agent_secrets_test",0).edit().clear().commit()
        context.getSharedPreferences("owner_power",0).edit().clear().commit()
        return SecureConfig(context,useEncryptedPrefs=false).apply {
            groqApiKey="synthetic-key-one";groqEndpoint=server.url("/chat").toString();groqModel="synthetic-model"
        }
    }
    @Test fun deniedProcessingMakesNoWireRequest()=runBlocking {
        MockWebServer().use { server ->
            server.start();val cfg=config(server)
            val client=GroqClient(cfg,allowInsecureTestEndpoint=true,sleeper={})
            var checks=0
            try {
                client.completeJson("public facts",null,"synthetic-draft",publicBusinessDraft=true,requestPermit={endpoint,model->
                    checks++;assertEquals(cfg.groqEndpoint,endpoint);assertEquals(cfg.groqModel,model);false
                });fail("Denied processing must not complete")
            } catch(_:Exception) {}
            assertTrue(checks>0);assertEquals(0,server.requestCount)
        }
    }
    @Test fun keyRotationRechecksConsentBeforeNextCredential()=runBlocking {
        MockWebServer().use { server ->
            server.start();val cfg=config(server).apply { groqApiKey2="synthetic-key-two" }
            server.enqueue(MockResponse().setResponseCode(429).setHeader("Retry-After","60").setBody("{}"))
            val client=GroqClient(cfg,allowInsecureTestEndpoint=true,sleeper={})
            var checks=0
            try {
                client.completeJson("public facts",null,"synthetic-draft",publicBusinessDraft=true,requestPermit={_,_->++checks==1})
                fail("Revoked processing must not complete")
            } catch(_:Exception) {}
            assertTrue(checks>=2);assertEquals(1,server.requestCount)
        }
    }
    @Test fun genericBusinessSystemExcludesDeviceBusinessAndPrivateGuidance()=runBlocking {
        MockWebServer().use { server ->
            server.start();val cfg=config(server).apply { agentName="PRIVATE_DEVICE_NAME" }
            val response=JSONObject().put("choices",org.json.JSONArray().put(JSONObject().put("message",JSONObject()
                .put("content","{\"draft\":\"synthetic\"}")).put("finish_reason","stop")))
            server.enqueue(MockResponse().setHeader("Content-Type","application/json").setBody(response.toString()))
            val client=GroqClient(cfg,allowInsecureTestEndpoint=true,sleeper={})
            var privateReads=0;client.setRuntimeContextProvider { privateReads++;"PRIVATE_OTHER_BUSINESS" }
            client.completeJson("PUBLIC_REQUEST",null,"synthetic-draft",publicBusinessDraft=true,requestPermit={_,_->true})
            val body=server.takeRequest().body.readUtf8()
            assertEquals(0,privateReads);assertFalse(body.contains("PRIVATE_OTHER_BUSINESS"));assertFalse(body.contains("PRIVATE_DEVICE_NAME"))
            assertTrue(body.contains("no phone, account, posting"))
        }
    }
}
