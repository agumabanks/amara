package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerConsultationsOwnershipTest {
    private lateinit var context:Context
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("manager_consultations",0).edit().clear().commit()
    }
    private fun open(store:ManagerConsultations=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec))=store.open("source","shop","customer","Customer","When is delivery?")
    private fun verified()=SideEffectOutcome.Verified(VerificationEvidence(true,1.0,"com.whatsapp","SENT",100))
    @Test fun sameSourceCannotChooseAnotherCustomerTargetOrQuestion() {
        val store=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec);val ref=open(store)
        for(args in listOf(listOf("other","Customer","When is delivery?"),listOf("customer","Other","When is delivery?"),listOf("customer","Customer","What is the price?")))
            assertThrows(IllegalStateException::class.java) { store.open("source","shop",args[0],args[1],args[2]) }
        assertEquals("customer",store.get(ref)!!.getString("contactId"))
        assertEquals("When is delivery?",store.get(ref)!!.getString("question"))
        assertNotEquals(ref,store.open("source","other-shop","other","Other","Other question"))
    }
    @Test fun claimedAndUncertainCasesRemainVisibleWithoutReclaimingAcrossRestart() {
        val store=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec);val ref=open(store)
        assertNotNull(store.claim(ref,"answer-1","Tomorrow"))
        assertTrue(store.pending("shop").single().contains("delivery unresolved"))
        assertTrue(store.waitingReferences("shop").isEmpty())
        assertTrue(store.finish(ref,"answer-1",SideEffectOutcome.Uncertain("unknown")))
        val reopened=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec)
        assertTrue(reopened.pending("shop").single().contains("delivery unverified"))
        assertNull(reopened.claim(ref,"answer-2","Retry"))
        assertTrue(reopened.pending("other-shop").isEmpty())
    }
    @Test fun onlyMatchingClaimCanFinishAndTerminalStateIsNotOverwritten() {
        val store=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec);val ref=open(store)
        assertFalse(store.finish(ref,"answer",verified()))
        store.claim(ref,"answer","Tomorrow")
        assertFalse(store.finish(ref,"different",verified()))
        assertEquals("CLAIMED",store.get(ref)!!.getString("state"))
        assertTrue(store.finish(ref,"answer",verified()))
        assertFalse(store.finish(ref,"answer",SideEffectOutcome.Uncertain("late")))
        assertEquals("ANSWERED",store.get(ref)!!.getString("state"));assertTrue(store.pending("shop").isEmpty())
        assertEquals(ref,open(store));assertNull(store.claim(ref,"new-answer","Replay"))
    }
    @Test fun failedRejectedAndUnverifiedDuplicatesNeverResolveTheCase() {
        val outcomes=listOf(SideEffectOutcome.Failed("offline"),SideEffectOutcome.Rejected("permission"),
            SideEffectOutcome.DuplicateBlocked(SideEffectState.UNCERTAIN),SideEffectOutcome.Verified(VerificationEvidence.impossible("not observed")))
        outcomes.forEachIndexed { i,outcome ->
            val store=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec)
            val ref=store.open("source-$i","shop","customer","Customer","Question-$i")
            store.claim(ref,"answer-$i","Answer")
            assertTrue(store.finish(ref,"answer-$i",outcome));assertEquals("NEEDS_REVIEW",store.get(ref)!!.getString("state"))
        }
        assertEquals(outcomes.size,ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec).pending("shop").size)
    }
    @Test fun duplicateVerifiedOutcomeCanCloseOnlyItsExactClaim() {
        val store=ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec);val ref=open(store);store.claim(ref,"answer","Answer")
        assertTrue(store.finish(ref,"answer",SideEffectOutcome.DuplicateBlocked(SideEffectState.VERIFIED)))
        assertEquals("ANSWERED",store.get(ref)!!.getString("state"))
    }
    @Test fun twoStoreInstancesCannotBothClaimTheSameAnswer() {
        val ref=open();val pool=Executors.newFixedThreadPool(2);val start=CountDownLatch(1)
        try {
            val results=(1..2).map { i -> pool.submit<Boolean> { start.await(5,TimeUnit.SECONDS);ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec).claim(ref,"answer-$i","Answer-$i")!=null } }
            start.countDown();assertEquals(1,results.count { it.get(5,TimeUnit.SECONDS) })
            assertEquals("CLAIMED",ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec).get(ref)!!.getString("state"))
            assertEquals(1,ManagerConsultations(context,co.sanaa.agent.core.TestConsultationCodec).pending("shop").size)
        } finally { pool.shutdownNow() }
    }
}
