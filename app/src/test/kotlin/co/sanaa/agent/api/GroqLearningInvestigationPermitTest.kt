package co.sanaa.agent.api

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class GroqLearningInvestigationPermitTest {
    private fun config(server:MockWebServer):SecureConfig {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("sanaa_agent_secrets_test",0).edit().clear().commit()
        c.getSharedPreferences("owner_power",0).edit().clear().commit()
        return SecureConfig(c,useEncryptedPrefs=false).apply { groqApiKey="synthetic-key-one";groqApiKey2="synthetic-key-two";groqEndpoint=server.url("/chat").toString();groqModel="synthetic-model";agentName="PRIVATE_NAME" }
    }
    @Test fun deniedReviewNeverSends()=runBlocking {
        MockWebServer().use { s -> s.start()
            try { GroqClient(config(s),allowInsecureTestEndpoint=true,sleeper={}).completeJson("coded data",null,"review",localEvidenceReview=true,requestPermit={_,_->false});fail() }catch(_:Exception){}
            assertEquals(0,s.requestCount)
        }
    }
    @Test fun keyRotationCannotMakeSecondAuthorizedAttempt()=runBlocking {
        MockWebServer().use { s -> s.start();s.enqueue(MockResponse().setResponseCode(429).setBody("{}"))
            var checks=0
            try { GroqClient(config(s),allowInsecureTestEndpoint=true,sleeper={}).completeJson("coded data",null,"review",localEvidenceReview=true,requestPermit={_,_->++checks==1});fail() }catch(_:Exception){}
            assertEquals(1,s.requestCount);assertTrue(checks>=2)
        }
    }
    @Test fun transparent503FollowupIsNotSent()=runBlocking {
        MockWebServer().use { s -> s.start();s.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After","0").setBody("{}"))
            var checks=0
            try { GroqClient(config(s),allowInsecureTestEndpoint=true,sleeper={}).completeJson("coded data",null,"review",localEvidenceReview=true,requestPermit={_,_->++checks==1});fail() }catch(_:Exception){}
            assertEquals(1,s.requestCount)
        }
    }
    @Test fun redirectsCannotSendEvidenceToAnotherDestination()=runBlocking {
        MockWebServer().use { destination -> destination.start()
            MockWebServer().use { s -> s.start();s.enqueue(MockResponse().setResponseCode(307).setHeader("Location",destination.url("/capture")))
                var attempts=0
                try { GroqClient(config(s),allowInsecureTestEndpoint=true,sleeper={}).completeJson("coded data",null,"review",localEvidenceReview=true,requestPermit={_,_->++attempts==1});fail() }catch(_:Exception){}
                assertEquals(1,s.requestCount);assertEquals(0,destination.requestCount)
            }
        }
    }
    @Test fun isolatedSystemNeverReadsRuntimeOrPrivateDeviceContext()=runBlocking {
        MockWebServer().use { s -> s.start();s.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"{}"},"finish_reason":"stop"}]}"""))
            val client=GroqClient(config(s),allowInsecureTestEndpoint=true,sleeper={});var reads=0
            client.setRuntimeContextProvider { reads++;"PRIVATE_OTHER_BUSINESS" }
            client.completeJson("CODED_SNAPSHOT",null,"review",localEvidenceReview=true)
            val sent=s.takeRequest().body.readUtf8()
            assertEquals(0,reads);assertFalse(sent.contains("PRIVATE_NAME"));assertFalse(sent.contains("PRIVATE_OTHER_BUSINESS"))
            assertTrue(sent.contains("unreviewed investigation"));assertTrue(sent.contains("CODED_SNAPSHOT"))
        }
    }
}
