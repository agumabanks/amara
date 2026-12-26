package co.sanaa.agent.core.shorts

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PublicYouTubeProofTest {
    private fun data(name:String)=JSONObject(javaClass.getResourceAsStream("/youtube/20261019/$name.json")!!.bufferedReader().readText())
    @Test fun observedPublicChannelAndVideoExposeBoundIdentityAndFullDescription() {
        val c=PublicYouTubeProof.inventory(data("channel"),"@soko24-co",1000)!!
        val v=PublicYouTubeProof.video(data("video"))!!
        assertEquals("UCh1LfL3ffplWcM43npCjykw",c.channelId)
        assertEquals(c.channelId,v.channelId);assertTrue(v.public)
        assertTrue(v.description.contains("https://soko24.co/product/"))
        assertEquals(1791764605000L,v.publishedAt)
        assertNull(PublicYouTubeProof.inventory(data("channel"),"@other",1000))
        val wrong=data("channel");wrong.getJSONObject("microformat").getJSONObject("microformatDataRenderer").put("urlCanonical","https://evil.example/channel/")
        assertNull(PublicYouTubeProof.inventory(wrong,"@soko24-co",1000))
    }
    @Test fun recoveryAndFinalProofShareOneInclusiveWindow() {
        val video = PublicYouTubeProof.video(data("video"))!!
        val before = PublicYouTubeProof.Inventory(video.handle, video.channelId, emptySet(), video.publishedAt)
        val after = before.copy(videoIds = setOf(video.id))
        fun accepts(age: Long) = PublicYouTubeProof.newPublication(before, after, video,
            video.title, video.description, before.at + age)
        assertFalse(accepts(-1))
        assertTrue(accepts(0))
        assertTrue(accepts(86_400_000))
        assertFalse(accepts(86_400_001))
    }
    @Test fun aNewIdCompleteCaptionCorrectChannelAndFreshTimestampAreAllRequired() {
        val v=PublicYouTubeProof.video(data("video"))!!
        val before=PublicYouTubeProof.Inventory(v.handle,v.channelId,setOf("oldvideo123"),v.publishedAt-2000)
        val after=before.copy(videoIds=before.videoIds+v.id,at=v.publishedAt+1000)
        fun proof(b:PublicYouTubeProof.Inventory=before,a:PublicYouTubeProof.Inventory=after,x:PublicYouTubeProof.Video=v)=
            PublicYouTubeProof.newPublication(b,a,x,v.title,v.description,v.publishedAt+2000)
        assertTrue(proof())
        assertFalse(proof(b=before.copy(videoIds=before.videoIds+v.id)))
        assertFalse(proof(a=after.copy(videoIds=emptySet())))
        for(x in listOf(v.copy(channelId="UC"+"x".repeat(22)),v.copy(handle="@other"),v.copy(title="Other title"),
            v.copy(description="Same headline but different content"),v.copy(public=false),v.copy(publishedAt=before.at-1001)))assertFalse(proof(x=x))
        assertFalse(proof(a=after.copy(channelId="UC"+"x".repeat(22))))
        assertFalse(PublicYouTubeProof.newPublication(before,after,v,v.title,"",v.publishedAt+2000))
        assertFalse(PublicYouTubeProof.newPublication(before,after,v,v.title,v.description,before.at+86400001))
    }
    @Test fun privateUnlistedMissingMetadataAndDateOnlyEvidenceCannotCertifyPublicSuccess() {
        for(change in listOf<(JSONObject)->Unit>(
            {it.getJSONObject("videoDetails").put("isPrivate",true)},
            {it.getJSONObject("videoDetails").put("isCrawlable",false)},
            {it.getJSONObject("microformat").getJSONObject("playerMicroformatRenderer").put("isUnlisted",true)},
            {it.getJSONObject("playabilityStatus").put("status","LOGIN_REQUIRED")})) {
            val d=data("video");change(d);assertFalse(PublicYouTubeProof.video(d)!!.public)
        }
        val date=data("video");date.getJSONObject("microformat").getJSONObject("playerMicroformatRenderer").put("publishDate","2026-10-11")
        assertNull(PublicYouTubeProof.video(date))
        val mismatch=data("video");mismatch.getJSONObject("microformat").getJSONObject("playerMicroformatRenderer").put("externalVideoId","other-id123")
        assertNull(PublicYouTubeProof.video(mismatch))
    }
    @Test fun boundedJsonExtractionHandlesStringsEscapesAndNeverExecutesScripts() {
        val value=JSONObject().put("caption","Braces { } and \"quoted\" text").put("nested",JSONObject().put("ok",true))
        val html="<script>var ytInitialData = $value; neverExecute();</script>"
        assertEquals(value.toString(),PublicYouTubeProof.json(html,"ytInitialData")!!.toString())
        assertNull(PublicYouTubeProof.json(html,"arbitraryCode"))
        assertNull(PublicYouTubeProof.json("var ytInitialData = {broken};","ytInitialData"))
        assertNull(PublicYouTubeProof.json("x".repeat(8000001),"ytInitialData"))
    }
}
