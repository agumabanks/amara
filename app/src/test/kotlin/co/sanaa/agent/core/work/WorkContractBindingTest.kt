package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ContentHashing
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class WorkContractBindingTest {
    private fun contract()=WorkContract("id","objective","owner",listOf("one","two"),listOf("correct"),2000,
        listOf("dependency"),setOf("device","whatsapp"),DataClassification.CUSTOMER_DATA,1000,
        ApprovalPolicy("policy",setOf("send","publish")),listOf("verify"),listOf("uncertain"),listOf(FollowUp("check",1500)),1000,500)
    @Test fun everyAssignmentTermIsBound() {
        val c=contract()
        val changed=listOf(c.copy(id="other"),c.copy(objective="other"),c.copy(owner="other"),c.copy(deliverables=listOf("other")),
            c.copy(successCriteria=listOf("other")),c.copy(deadlineMs=2001),c.copy(dependencies=listOf("other")),c.copy(allowedSystems=setOf("other")),
            c.copy(dataClassification=DataClassification.PUBLIC),c.copy(budgetUgx=1001),c.copy(approvalPolicy=c.approvalPolicy.copy(standingPolicyId="other")),
            c.copy(approvalPolicy=c.approvalPolicy.copy(requireFreshApprovalFor=setOf("other"))),c.copy(verificationRules=listOf("other")),
            c.copy(escalationConditions=listOf("other")),c.copy(followUpObligations=listOf(FollowUp("other",1500))),
            c.copy(followUpObligations=listOf(FollowUp("check",1501))),c.copy(createdAtMs=1001),c.copy(freshnessWindowMs=501))
        for(value in changed)assertNotEquals(c.fingerprint(),value.fingerprint())
        assertEquals(changed.size,changed.map {it.fingerprint()}.distinct().size)
    }
    @Test fun exactCaseWhitespaceAndUnicodeRemainDistinct() {
        val c=contract()
        for(value in listOf(c.copy(owner="OWNER"),c.copy(owner=" owner"),c.copy(objective="Objective"),c.copy(verificationRules=listOf("Verify"))))
            assertNotEquals(c.fingerprint(),value.fingerprint())
        assertNotEquals(c.copy(owner="é").fingerprint(),c.copy(owner="e\u0301").fingerprint())
    }
    @Test fun typedFramingPreventsSeparatorAndNullCollisions() {
        val c=contract()
        assertNotEquals(c.copy(deliverables=listOf("a|b","c")).fingerprint(),c.copy(deliverables=listOf("a","b|c")).fingerprint())
        assertNotEquals(c.copy(objective="x§y",deliverables=listOf("z")).fingerprint(),c.copy(objective="x",deliverables=listOf("y§z")).fingerprint())
        assertNotEquals(c.copy(budgetUgx=null).fingerprint(),c.copy(budgetUgx=0).fingerprint())
        assertNotEquals(c.copy(approvalPolicy=ApprovalPolicy(null)).fingerprint(),c.copy(approvalPolicy=ApprovalPolicy("")).fingerprint())
        assertNotEquals(c.copy(deadlineMs=null).fingerprint(),c.fingerprint())
    }
    @Test fun setsAreOrderIndependentButOrderedRequirementsAndFollowupsAreNot() {
        val c=contract()
        assertEquals(c.fingerprint(),c.copy(allowedSystems=linkedSetOf("whatsapp","device"),approvalPolicy=ApprovalPolicy("policy",linkedSetOf("publish","send"))).fingerprint())
        assertNotEquals(c.fingerprint(),c.copy(deliverables=c.deliverables.reversed()).fingerprint())
        assertEquals(c.fingerprint(),c.copy().fingerprint())
        assertTrue(c.fingerprint().matches(Regex("[a-f0-9]{64}")))
    }
    private fun withMemory(block:(AmaraMemory)->Unit) {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        AmaraMemory(context).use(block)
    }
    @Test fun changedAndLegacyBindingNeverRewriteRunOrTakeLease()=withMemory { memory ->
        val c=contract();val store=SqliteWorkflowStore(memory)
        assertTrue(store.ensureRun(c.id,c.fingerprint(),3,1000));val original=memory.findWorkflowRun(c.id)
        assertFalse(store.ensureRun(c.id,c.copy(owner="other").fingerprint(),3,1500))
        assertEquals(original,memory.findWorkflowRun(c.id));assertTrue(store.ensureRun(c.id,c.fingerprint(),3,1500))
        assertEquals(original,memory.findWorkflowRun(c.id))
        val legacy=ContentHashing.hash(listOf(c.objective,c.deliverables.joinToString("|"),c.allowedSystems.sorted().joinToString(",")).joinToString("§"))
        assertTrue(store.ensureRun("legacy",legacy,3,1000));val retained=memory.findWorkflowRun("legacy")
        assertFalse(store.ensureRun("legacy",c.copy(id="legacy").fingerprint(),3,1500))
        assertEquals(retained,memory.findWorkflowRun("legacy"));assertTrue(memory.allSideEffectTransactions().isEmpty())
    }
    @Test fun concurrentSameIdDifferentTermsOnlyOneCanBeAdmitted()=withMemory { memory ->
        val pool=Executors.newFixedThreadPool(2);val start=CountDownLatch(1)
        try {
            val terms=listOf(contract(),contract().copy(owner="other"))
            val results=terms.map { c -> pool.submit<Boolean> { start.await();SqliteWorkflowStore(memory).ensureRun(c.id,c.fingerprint(),3,1000) } }
            start.countDown();assertEquals(1,results.count { it.get(10,TimeUnit.SECONDS) })
            assertTrue(memory.findWorkflowRun("id")!!.contractFingerprint in terms.map {it.fingerprint()})
        } finally { pool.shutdownNow() }
    }
}
