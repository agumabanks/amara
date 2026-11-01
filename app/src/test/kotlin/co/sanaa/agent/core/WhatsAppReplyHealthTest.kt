package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.WhatsAppInbound
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WhatsAppReplyHealthTest {
    private lateinit var context:Context
    private val now=3L*86_400_000
    @Before fun reset() { context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_whatsapp_intake.db") }
    private fun inbound(at:Long,group:Boolean=false,call:Boolean=false)=WhatsAppInbound("Synthetic private buyer","Synthetic private body","Synthetic private buyer",group,call,at,"synthetic-origin")

    @Test fun separatesOutcomesAndOverdueWaitingWithoutPretendingReviewIsDelivered() = WhatsAppIntakeStore(context).use { store ->
        fun receive(at:Long,state:String?=null,group:Boolean=false,call:Boolean=false):String {
            val id=store.received(inbound(at,group,call),"notice",at)
            if(state!=null)store.disposition(id,state,"synthetic",at+100)
            return id
        }
        receive(now-100_000,"QUEUED");receive(now-10_000,"DEFERRED")
        receive(now-200_000,"NEEDS_REVIEW");receive(now-500_000,"HELD_POLICY")
        receive(now-400_000,"ANSWERED");receive(now-300_000,"NO_REPLY_NEEDED")
        receive(now-1000,"DELIVERY_VERIFIED")
        receive(now-86_400_001,"NEEDS_REVIEW");receive(now+10_000)
        receive(now-20_000,group=true);receive(now-30_000,call=true)
        val manager=receive(now-40_000);store.noteManagerCandidate(manager)
        store.unparsed("unreadable",now-1000,"no_readable_incoming_message",now-1000)
        store.unparsed("summary",now-1000,"grouped_notification_snapshot",now-1000)
        store.unparsed("echo",now-1000,"owner_message_echo",now-1000)
        val health=store.replyHealth(now)
        assertEquals(7,health["observed"]);assertEquals(1,health["verifiedReplies"])
        assertEquals(1,health["alreadyAnswered"]);assertEquals(1,health["noReplyNeeded"])
        assertEquals(2,health["waiting"]);assertEquals(1,health["overdueWaiting"])
        assertEquals(100_000L,health["oldestWaitingMs"])
        assertEquals(1,health["needsReview"]);assertEquals(1,health["policyHeld"])
        assertEquals(1,health["unreadableNotices"])
        assertFalse(health.toString().contains("Synthetic private"))
    }
    @Test fun verifiedTimingSurvivesRescansAndComputesMedianAndTailOnlyFromVerifiedReplies() = WhatsAppIntakeStore(context).use { store ->
        for((index,duration) in listOf(10_000L,30_000L,120_000L).withIndex()) {
            val at=now-500_000-index
            val event=inbound(at);val id=store.received(event,"notice",at)
            store.disposition(id,"DELIVERY_VERIFIED","verified",at+duration)
            store.received(event,"notice",now)
            store.disposition(id,"QUEUE_RECORDED","duplicate",now)
        }
        val failed=store.received(inbound(now-600_000),"failed",now-600_000)
        store.disposition(failed,"NEEDS_REVIEW","uncertain",now)
        val health=store.replyHealth(now)
        assertEquals(3,health["latencySamples"]);assertEquals(30_000L,health["medianReplyMs"])
        assertEquals(120_000L,health["p95ReplyMs"]);assertEquals(1,health["needsReview"])
    }
    @Test fun noSamplesMeansUnknownTimeAndArchivesAreNotWaiting() = WhatsAppIntakeStore(context).use { store ->
        store.received(inbound(now-2000),"notice",now-2000)
        store.archiveBefore(now-1000,now)
        val health=store.replyHealth(now)
        assertEquals(1,health["observed"]);assertEquals(1,health["ownerArchived"])
        assertEquals(0,health["waiting"]);assertEquals(0,health["latencySamples"])
        assertEquals(-1L,health["medianReplyMs"]);assertEquals(-1L,health["p95ReplyMs"])
    }
}
