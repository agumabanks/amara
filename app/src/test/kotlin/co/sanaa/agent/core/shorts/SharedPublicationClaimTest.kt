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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class SharedPublicationClaimTest {
    private fun setup(server:MockWebServer):Pair<android.content.Context,BackendSync> {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        File(c.filesDir,"youtube-shared-claims").deleteRecursively();OwnerPower(c).setOn(true)
        val config=SecureConfig(c,false);config.backendUrl=server.url("/api/agent").toString()
        config.agentToken="test-device-token";config.deviceId="test-device";config.configSyncEnabled=true
        return c to BackendSync(c,config)
    }
    private fun respond(request:RecordedRequest,allowed:Boolean=true):MockResponse {
        // Keep the recorded request available for the dispatch-safety assertions.
        val body=JSONObject(request.body.clone().readUtf8())
        return MockResponse().setHeader("Content-Type","application/json").setBody(JSONObject()
            .put("allowed",allowed).put("claim_id",body.getString("claim_id"))
            .put("youtube_quota_version",1).put("youtube_24h_cap",2).toString())
    }
    @Test fun durablePrivateClaimPrecedesArmingAndCannotArmTwice()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest)=respond(r)};server.start()
        val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@catalogue","1:2","original-work","a".repeat(64),c)
            assertTrue(claim.acquire());val file=File(c.filesDir,"youtube-shared-claims").listFiles()!!.single()
            var row=JSONObject(file.readText());assertEquals("PREPARING",row.getString("state"))
            assertTrue(row.getString("lease_token").length>=32);assertEquals(ContentHashing.hash("original-work"),row.getString("work_hash"))
            val before=PublicYouTubeProof.Inventory("@catalogue","UC"+"x".repeat(22),setOf("oldvideo123"),1000)
            claim.bindPublicBefore(before,"Exact title","Exact complete caption")
            row=JSONObject(file.readText());assertEquals(1000L,row.getJSONObject("public_before").getLong("at"))
            assertTrue(claim.arm());assertFalse(claim.arm());assertEquals("ACTING",JSONObject(file.readText()).getString("state"))
            assertTrue(claim.finish(true,false,"Exact public ID proof"));assertEquals("VERIFIED",JSONObject(file.readText()).getString("state"))
            assertEquals(3,server.requestCount)
            repeat(3){assertEquals("Bearer test-device-token",server.takeRequest().getHeader("Authorization"))}
        }finally{server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun lostArmAcknowledgementNeverEntersTheTriggerAndReleasesOnlyProvenPreparation()=runBlocking {
        val server=MockWebServer();var arm=0
        server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest):MockResponse {
            val body=r.body.clone().readUtf8();val operation=JSONObject(body).getString("operation")
            if(operation=="arm"){arm++;return MockResponse().setResponseCode(503)}
            return respond(r)
        }};server.start();val(c,backend)=setup(server)
        try {
            val claim=SharedPublicationClaim(backend,"@catalogue","1:2","work","a".repeat(64),c)
            assertTrue(claim.acquire())
            try{claim.arm();fail("Unacknowledged arming cannot authorize dispatch")}catch(_:IllegalStateException){}
            val file=File(c.filesDir,"youtube-shared-claims").listFiles()!!.single()
            assertEquals("ARM_REQUESTED",JSONObject(file.readText()).getString("state"))
            claim.abandonPreparation();assertEquals("NOT_DISPATCHED",JSONObject(file.readText()).getString("state"));assertEquals(1,arm)
            server.takeRequest();server.takeRequest()
            val released=JSONObject(server.takeRequest().body.readUtf8())
            assertEquals("not_dispatched",released.getString("outcome"));assertFalse(released.getBoolean("external_trigger_dispatched"))
        }finally{server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
    @Test fun deniedSharedClaimCannotArmOrAuthorizeAnExternalTrigger()=runBlocking {
        val server=MockWebServer();server.dispatcher=object:Dispatcher(){override fun dispatch(r:RecordedRequest)=respond(r,false)};server.start()
        val(c,backend)=setup(server)
        try{
            val claim=SharedPublicationClaim(backend,"@catalogue","1:2","work","a".repeat(64),c)
            assertFalse(claim.acquire());assertFalse(claim.arm());claim.abandonPreparation();assertEquals(1,server.requestCount)
            assertEquals("DENIED",JSONObject(File(c.filesDir,"youtube-shared-claims").listFiles()!!.single().readText()).getString("state"))
        }finally{server.shutdown();File(c.filesDir,"youtube-shared-claims").deleteRecursively()}
    }
}
