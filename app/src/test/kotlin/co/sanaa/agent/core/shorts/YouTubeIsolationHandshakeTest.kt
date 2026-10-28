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
            return MockResponse().setBody(JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id")).put("isolation_version",2).put("youtube_quota_version",1).put("youtube_24h_cap",2).toString())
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

    @Test fun isolationAcknowledgementWithoutQuotaStillCannotAuthorizeDispatch()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8())
            return MockResponse().setBody(JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id")).put("isolation_version",2).toString())
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertFalse(claim.acquire());assertFalse(claim.arm());assertEquals("COORDINATION_QUOTA_UNVERIFIED",claim.denialReason)
            assertEquals(2,server.requestCount)
            assertEquals("NOT_DISPATCHED",JSONObject(File(c.filesDir,"youtube-shared-claims").listFiles()!!.single().readText()).getString("state"))
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun quotaMustAlsoBeAcknowledgedAtArmAndLostAckCannotEnterTrigger()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8());val reply=JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id")).put("isolation_version",2)
            if(body.getString("operation")=="acquire")reply.put("youtube_quota_version",1).put("youtube_24h_cap",2)
            return MockResponse().setBody(reply.toString())
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertTrue(claim.acquire());var triggers=0
            if(claim.arm())triggers++
            assertEquals(0,triggers);assertFalse(claim.arm());claim.abandonPreparation()
            assertEquals(3,server.requestCount)
            server.takeRequest();server.takeRequest()
            val finish=JSONObject(server.takeRequest().body.readUtf8());assertEquals("not_dispatched",finish.getString("outcome"));assertFalse(finish.getBoolean("external_trigger_dispatched"))
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun sharedCapDenialRetainsNamedBlockerWithoutEnteringTrigger()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8());val arm=body.getString("operation")=="arm"
            return MockResponse().setBody(JSONObject().put("allowed",!arm).put("state",if(arm)"RATE_CAP" else "PREPARING")
                .put("claim_id",body.getString("claim_id")).put("isolation_version",2).put("youtube_quota_version",1).put("youtube_24h_cap",2).toString())
        }};server.start();val(c,backend)=setup(server)
        c.getSharedPreferences("work_blockers",0).edit().clear().commit()
        val observation=EvaluationJournal(c).start(60_000)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertTrue(claim.acquire());assertFalse(claim.arm());assertEquals("RATE_CAP",claim.denialReason)
            val blockers=c.getSharedPreferences("work_blockers",0).all.values.map { JSONObject(it.toString()) }
            assertTrue(blockers.any { it.optString("failure_class")=="RATE_CAP" })
            val events=File(c.filesDir,observation.getString("file")).readLines().map { JSONObject(it) }
            assertTrue(events.any { it.toString().contains("RATE_CAP") && it.toString().contains("shared_registered_destination") })
            claim.abandonPreparation();assertEquals(3,server.requestCount)
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun quotaLargerThanSafetyMaximumCannotAuthorizeUpload()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=JSONObject(r.body.clone().readUtf8())
            return MockResponse().setBody(JSONObject().put("allowed",true).put("claim_id",body.getString("claim_id"))
                .put("isolation_version",2).put("youtube_quota_version",1).put("youtube_24h_cap",100).toString())
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@shop","1:2","work","a".repeat(64),c,"b".repeat(64))
            assertFalse(claim.acquire());assertFalse(claim.arm());assertEquals(2,server.requestCount)
        } finally {server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
}
