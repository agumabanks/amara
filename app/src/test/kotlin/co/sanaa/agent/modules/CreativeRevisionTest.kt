package co.sanaa.agent.modules
import co.sanaa.agent.core.work.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CreativeRevisionTest {
    private fun item(kind:WorkKind,ad:JSONObject?=null)=WorkItem("unchanged-key",Domain.WHATSAPP,kind,
        JSONObject().apply { if(ad!=null) put("ad",ad) },baseValueKes=1.0,deadline=9999999999999L,
        urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
    @Test fun retiredPreparedArtworkCannotBeRelabelledForAnyPublishingChannel() {
        val old=AmaraAdSpec("Annual Report Design","From UGX 800,000",null,"Sanaa Media").toJson().put("version","amara-creative-v8")
        for(kind in listOf(WorkKind.WA_BROADCAST,WorkKind.TIKTOK_POST_PUBLISH,WorkKind.TIKTOK_STORY_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH)) {
            val work=item(kind,old);val before=work.payload.toString()
            assertNotNull(CreativeRevision.blocker(work))
            assertEquals(before,work.payload.toString());assertEquals("unchanged-key",work.dedupeKey)
        }
    }
    @Test fun freshAndUnboundFutureWorkIsAvailableWhileCustomerAndReadOnlyWorkRemainIndependent() {
        val fresh=AmaraAdSpec("Stamp","UGX 35,000",null,"Sanaa Media").toJson()
        assertNull(CreativeRevision.blocker(item(WorkKind.WA_BROADCAST,fresh)))
        assertNull(CreativeRevision.blocker(item(WorkKind.TIKTOK_POST_PUBLISH)))
        val old=JSONObject(fresh.toString()).put("version","amara-creative-v8")
        assertNull(CreativeRevision.blocker(item(WorkKind.WA_REPLY_INBOUND,old)))
        val read=item(WorkKind.WA_BROADCAST,old);read.payload.put("read_only",true)
        assertNull(CreativeRevision.blocker(read))
    }
    @Test fun savedMediaWithoutRevisionCannotBypassTheRetiredArtworkGuard() {
        val saved=item(WorkKind.TIKTOK_STORY_PUBLISH)
        saved.payload.put("media_uri","content://saved/old-photo")
        assertNotNull(CreativeRevision.blocker(saved))
        assertEquals("content://saved/old-photo",saved.payload.optString("media_uri"))
    }
    @Test fun unpreparedCatalogueIdentityIsNotRetiredArtworkButSavedMediaStillIs() {
        val work=item(WorkKind.YOUTUBE_SHORT_PUBLISH).copy(dedupeKey="youtube-original:channel:shop:bucket")
        work.payload.put("catalogue_cycle",true).put("source_post_key",work.dedupeKey)
        assertNull(CreativeRevision.blocker(work))
        work.payload.put("prepared_media","/saved/old.mp4")
        assertNotNull(CreativeRevision.blocker(work))
        work.payload.remove("prepared_media");work.payload.put("source_post_key","older-source")
        assertNotNull(CreativeRevision.blocker(work))
    }
}
