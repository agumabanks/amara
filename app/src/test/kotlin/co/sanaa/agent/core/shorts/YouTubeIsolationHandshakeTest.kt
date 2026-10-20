package co.sanaa.agent.core.shorts

import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import co.sanaa.agent.api.BackendSync
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking
import java.io.File

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubeIsolationHandshakeTest {
    private fun setup(server:MockWebServer):Pair<android.content.Context,BackendSync> {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        File(c.filesDir,"youtube-shared-claims").deleteRecursively();OwnerPower(c).setOn(true)
        val config=SecureConfig(c,false);config.backendUrl=server.url("/api/agent").toString()
        config.agentToken="test-device-token";config.deviceId="test-device";config.configSyncEnabled=true
        return c to BackendSync(c,config)
    }
    @Test fun oldServerAcknowledgementCannotAuthorizeIsolatedDispatch()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8())
            return MockResponse().setBody(JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id")).toString())
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertFalse(claim.acquire());assertFalse(claim.arm())
            assertEquals("NOT_DISPATCHED",JSONObject(File(c.filesDir,"youtube-shared-claims").listFiles()!!.single().readText()).getString("state"))
            assertEquals(2,server.requestCount)
            val acquire=JSONObject(server.takeRequest().body.readUtf8());assertEquals(2,acquire.getInt("isolation_version"))
            val finish=JSONObject(server.takeRequest().body.readUtf8());assertFalse(finish.getBoolean("external_trigger_dispatched"))
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun acknowledgedIsolationPersistsBoundIdentityAndUncertainOutcome()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8())
            return MockResponse().setBody(JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id")).put("isolation_version",2).toString())
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertTrue(claim.acquire());claim.bindPublicBefore(null,"Title","Caption");assertTrue(claim.arm())
            assertTrue(claim.finish(false,false,"Unproven"))
            val row=JSONObject(File(c.filesDir,"youtube-shared-claims").listFiles()!!.single().readText())
            assertEquals(2,row.getInt("isolation_version"));assertEquals("UNCERTAIN",row.getString("state"))
            assertEquals("b".repeat(64),row.getString("content_identity"));claim.abandonPreparation();assertEquals(3,server.requestCount)
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
}
