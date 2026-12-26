package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubeIsolationPolicyTest {
    private fun tx(state:SideEffectState=SideEffectState.UNCERTAIN)=SideEffectTransaction("work",CapabilityIds.POST_YOUTUBE_SHORT,
        "@shop",ContentHashing.hash("Title\nCaption\n${"a".repeat(64)}"),null,state,1,2,"")
    private fun row()=JSONObject().put("work_key","work").put("work_hash",ContentHashing.hash("work"))
        .put("channel","@shop").put("title","Title").put("caption","Caption").put("media_sha256","a".repeat(64))
        .put("content_identity","b".repeat(64)).put("isolation_version",2).put("state","UNCERTAIN")
    @Test fun exactAcknowledgedFinishedUncertaintyIsAnItemQuarantine() {
        assertTrue(YouTubeIsolationPolicy.isolated(tx(),row()))
        assertFalse(YouTubeIsolationPolicy.channelHeld(listOf(tx()),"@shop",listOf(row())))
    }
    @Test fun missingOrLegacyJournalRetainsChannelHold() {
        assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(tx()),"@shop",emptyList()))
        assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(tx()),"@shop",listOf(row().put("isolation_version",1))))
    }
    @Test fun exactReconciledReceiptReleasesOnlyItsChannelHold() {
        val proven = tx()
        val other = tx().copy(idempotencyKey = "other-work")
        assertFalse(YouTubeIsolationPolicy.channelHeld(listOf(proven), "@shop", emptyList()) { it == proven })
        assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(proven, other), "@shop", emptyList()) { it == proven })
        assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(tx(SideEffectState.ACTING)), "@shop", emptyList()) { true })
    }
    @Test fun activeOrVerificationPendingCannotBecomeIsolated() {
        for(state in listOf(SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING))
            assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(tx(state)),"@shop",listOf(row())))
    }
    @Test fun journalMustMatchExactWorkChannelContentAndMedia() {
        for((field,value) in listOf("work_key" to "other","work_hash" to "c".repeat(64),"channel" to "@other",
            "caption" to "Different","media_sha256" to "d".repeat(64),"content_identity" to ""))
            assertFalse(field,YouTubeIsolationPolicy.isolated(tx(),row().put(field,value)))
    }
    @Test fun lostFinishAckRemainsChannelHoldUntilServerAcknowledgesRecovery() {
        val acting=row().put("state","ACTING")
        assertTrue(YouTubeIsolationPolicy.bindingMatches(tx(),acting))
        assertTrue(YouTubeIsolationPolicy.channelHeld(listOf(tx()),"@shop",listOf(acting)))
    }
    @Test fun anotherAccountIsNeverBorrowedForAHoldOrRecovery() {
        assertFalse(YouTubeIsolationPolicy.channelHeld(listOf(tx()),"@other",listOf(row())))
        assertFalse(YouTubeIsolationPolicy.isolated(tx().copy(target="@other"),row()))
    }
    @Test fun semanticIdentityIgnoresWhitespaceCaseAndRenderWorkSeeds() {
        assertEquals(YouTubeIsolationPolicy.identity("1:2","123"," TITLE ","Hello\nWorld"),
            YouTubeIsolationPolicy.identity("1:2","123","title","hello world"))
        assertNotEquals(YouTubeIsolationPolicy.identity("1:2","123","title","hello"),
            YouTubeIsolationPolicy.identity("1:3","123","title","hello"))
        assertNotEquals(YouTubeIsolationPolicy.identity("1:2","123","title","hello"),
            YouTubeIsolationPolicy.identity("1:2","124","title","hello"))
    }
    @Test fun terminalJournalsCannotStarveOldUnresolvedEvidence() {
        val rows=(0..200).map { "z$it" to row().put("state","DENIED") }+listOf("original" to row())
        assertEquals(listOf("original"),YouTubeIsolationPolicy.recoveryBatch(rows,null).map { it.first })
    }
    @Test fun batchesRotateOverMoreThanOneHundredUnresolvedClaims() {
        val rows=(0..249).map { "%03d".format(it) to row() }
        val first=YouTubeIsolationPolicy.recoveryBatch(rows,null)
        val second=YouTubeIsolationPolicy.recoveryBatch(rows,first.last().first)
        val third=YouTubeIsolationPolicy.recoveryBatch(rows,second.last().first)
        assertEquals(250,(first+second+third).map { it.first }.toSet().size)
        assertTrue(YouTubeIsolationPolicy.recoveryBatch(emptyList(),"missing").isEmpty())
    }
}
