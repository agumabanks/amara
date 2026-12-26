package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import androidx.test.core.app.ApplicationProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class ShortsHistoricalProofTest {
    private val tx=SideEffectTransaction("youtube-original:@catalogue:1:2:123",CapabilityIds.POST_YOUTUBE_SHORT,
        "@catalogue","a".repeat(64),null,SideEffectState.UNCERTAIN,1_000_000,1_060_000,"Original uncertain evidence")
    private val source=ShortsHistoricalProof.Source(tx.idempotencyKey,"1:2","A catalogue title","Exact catalogue caption and offering URL")
    private val video=ShortsHistoricalProof.PublicVideo("abcdefghijk","UC"+"x".repeat(22),"@catalogue",
        "UC"+"x".repeat(22),"@catalogue",source.title,source.caption,1_030_000,true,1)
    @Test fun exactOriginalContentAccountAndUploadWindowQualifyWithoutReuploading() {
        assertTrue(ShortsHistoricalProof.accepts(tx,tx.contentHash,source,video))
        assertTrue(ShortsHistoricalProof.accepts(tx,tx.contentHash,source,video.copy(description="Exact  catalogue caption and offering URL")))
        assertFalse(SideEffectState.canTransition(SideEffectState.UNCERTAIN,SideEffectState.VERIFIED))
    }
    @Test fun titleAloneOldMetadataAndDifferentAccountNeverResolveAnEffect() {
        for(v in listOf(video.copy(description="Different source"),video.copy(title="Different title"),
            video.copy(channelHandle="@other"),video.copy(channelInventoryHandle="@other"),
            video.copy(channelInventoryId="UC"+"y".repeat(22)),video.copy(publishedAt=tx.createdAt-2000),
            video.copy(publishedAt=tx.updatedAt+120001),video.copy(public=false),video.copy(matchingCandidates=0),
            video.copy(matchingCandidates=2),video.copy(id="invalid/url")))
            assertFalse(ShortsHistoricalProof.accepts(tx,tx.contentHash,source,v))
    }
    @Test fun changedReceiptOrMissingOriginalSourceRemainUnresolved() {
        assertFalse(ShortsHistoricalProof.accepts(tx,"b".repeat(64),source,video))
        for(s in listOf(source.copy(key="another-source"),source.copy(scope=""),source.copy(title=""),source.copy(caption="")))
            assertFalse(ShortsHistoricalProof.accepts(tx,tx.contentHash,s,video))
        for(state in SideEffectState.entries.filter { it!=SideEffectState.UNCERTAIN })
            assertFalse(ShortsHistoricalProof.accepts(tx.copy(state=state),tx.contentHash,source,video))
        assertFalse(ShortsHistoricalProof.accepts(tx.copy(capability=CapabilityIds.POST_TIKTOK),tx.contentHash,source,video))
    }
    @Test fun publicVideoCannotBeReusedForAnotherReceiptAndProofSurvivesReopen() {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        c.deleteDatabase("youtube_reconciliation.db")
        try {
            YouTubeReceiptReconciliation(c).use { proof ->
                assertTrue(proof.record(tx,tx.contentHash,source,video));assertTrue(proof.contains(tx))
                assertFalse(proof.contains(tx.copy(contentHash="b".repeat(64))))
                assertFalse(proof.contains(tx.copy(updatedAt=tx.updatedAt+1)))
                val other=tx.copy(idempotencyKey=tx.idempotencyKey+"-other")
                assertFalse(proof.record(other,other.contentHash,source.copy(key=other.idempotencyKey),video))
            }
            YouTubeReceiptReconciliation(c).use { assertTrue(it.contains(tx)) }
            assertEquals(SideEffectState.UNCERTAIN,tx.state)
            assertEquals("Original uncertain evidence",tx.evidence)
        } finally { c.deleteDatabase("youtube_reconciliation.db") }
    }
    @Test fun legacyCrossPostKeyBindsToItsRetainedOriginalSource() {
        val old=tx.copy(idempotencyKey="youtube:tiktok-due-123:@catalogue:recovery:456")
        assertTrue(ShortsHistoricalProof.accepts(old,old.contentHash,source.copy(key="tiktok-due-123"),video))
        assertFalse(ShortsHistoricalProof.accepts(old,old.contentHash,source,video))
    }
    @Test fun delayedNewPublicIdRequiresTheExactRetainedMediaContentHashAndSurvivesRestart() {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>();c.deleteDatabase("youtube_reconciliation.db")
        val media="d".repeat(64)
        val bound=source.copy(mediaSha256=media)
        val effect=tx.copy(contentHash=ContentHashing.hash("${bound.title}\n${bound.caption}\n$media"))
        val before=PublicYouTubeProof.Inventory(tx.target,video.channelId,setOf("oldvideo123"),tx.createdAt-500)
        val after=before.copy(videoIds=before.videoIds+video.id,at=tx.updatedAt+200000)
        val public=PublicYouTubeProof.Video(video.id,video.channelId,tx.target,source.title,source.caption,tx.updatedAt+150000,true)
        try {
            YouTubeReceiptReconciliation(c).use { proof ->
                assertFalse(proof.recordPublicTransition(effect,bound.copy(mediaSha256="e".repeat(64)),before,after,public,after.at))
                assertFalse(proof.recordPublicTransition(effect,bound,before.copy(videoIds=before.videoIds+video.id),after,public,after.at))
                assertFalse(proof.recordPublicTransition(effect,bound,before.copy(at=effect.createdAt+1),after,public,after.at))
                assertFalse(proof.recordPublicTransition(effect,bound.copy(key="other-effect"),before,after,public,after.at))
                assertTrue(proof.recordPublicTransition(effect,bound,before,after,public,after.at))
            }
            YouTubeReceiptReconciliation(c).use { assertTrue(it.contains(effect)) }
            assertEquals(SideEffectState.UNCERTAIN,effect.state)
        } finally { c.deleteDatabase("youtube_reconciliation.db") }
    }

}
