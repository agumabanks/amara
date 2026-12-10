package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * WG-02: Tests for durable group effect reconciliation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GroupEffectReconciliationTest {

    private lateinit var reconciliation: GroupEffectReconciliation

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Clear any existing state
        context.getSharedPreferences("group_effect_reconciliation", Context.MODE_PRIVATE).edit().clear().commit()
        reconciliation = GroupEffectReconciliation(context)
    }

    @Test fun onlyAttemptMediaCaptionGroupAndShopBoundProofCanReleaseFutureCadence() {
        val media="a".repeat(64);val caption="Original complete caption"
        val effect=SideEffectTransaction("work",CapabilityIds.BROADCAST_GROUP_WHATSAPP,"Exact Group",
            ContentHashing.hash("$caption\nphoto-sha256:$media"),null,SideEffectState.UNCERTAIN,100,200,"original uncertain evidence")
        val record=GroupEffectReconciliation.ReconciliationRecord("proof","work","work",
            ContentHashing.hash("group"),ContentHashing.hash("708:128"),"com.whatsapp",ContentHashing.hash(caption),media,
            100,300,GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
            GroupEffectReconciliation.EvidenceType.UI_READ_VERIFICATION,"b".repeat(64),"attempt-bound read proof")
        assertTrue(reconciliation.boundDeliveryProof(record,effect,"group","708:128",caption))
        for(changed in listOf(record.copy(originalAttemptAt=99),record.copy(originalWorkKey="other"),
            record.copy(mediaHash="c".repeat(64)),record.copy(captionHash="wrong"),record.copy(targetPackage="other"),
            record.copy(groupIdHash="other"),record.copy(shopScopeHash="other"),record.copy(evidenceHash=""),
            record.copy(evidenceType=GroupEffectReconciliation.EvidenceType.OWNER_CONFIRMATION),
            record.copy(resolution=GroupEffectReconciliation.Resolution.INSUFFICIENT_EVIDENCE)))
            assertFalse(reconciliation.boundDeliveryProof(changed,effect,"group","708:128",caption))
        reconciliation.append(record)
        assertTrue(reconciliation.provesDelivered(effect,"group","708:128",caption))
        assertFalse(reconciliation.provesDelivered(effect,"group","319:37",caption))
        assertEquals(SideEffectState.UNCERTAIN,effect.state)
        assertEquals("original uncertain evidence",effect.evidence)
    }

    @Test fun unresolvedAggregateCountsUnreconciledReceiptsAndIsolatesTargets() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        val memory = AmaraMemory(context)
        try {
            fun receipt(key: String, target: String, state: SideEffectState, capability: String = CapabilityIds.BROADCAST_GROUP_WHATSAPP) =
                SideEffectTransaction(key, capability, target, "hash", null, state, 1, 1, "test")
            memory.upsertSideEffectTransaction(receipt("one", "A", SideEffectState.UNCERTAIN))
            memory.upsertSideEffectTransaction(receipt("two", "B", SideEffectState.VERIFICATION_PENDING))
            memory.upsertSideEffectTransaction(receipt("three", "A", SideEffectState.VERIFIED))
            memory.upsertSideEffectTransaction(receipt("four", "A", SideEffectState.UNCERTAIN, CapabilityIds.REPLY_WHATSAPP))
            assertEquals(2, memory.unresolvedGroupEffectCount())
            assertEquals(1, memory.unresolvedGroupEffectCount("A"))
            assertEquals(0, memory.unresolvedGroupEffectCount("unknown"))
        } finally { memory.close() }
    }

    @Test fun sameIdIsIdempotentButCannotRewriteEvidenceAcrossInstances() {
        val record = GroupEffectReconciliation.ReconciliationRecord("immutable", "effect", "work",
            "group", "shop", "com.whatsapp", "caption", null, 1, 2,
            GroupEffectReconciliation.Resolution.INSUFFICIENT_EVIDENCE,
            GroupEffectReconciliation.EvidenceType.NONE, "evidence", "not proven")
        reconciliation.append(record)
        val other = GroupEffectReconciliation(ApplicationProvider.getApplicationContext<Context>())
        other.append(record)
        val failure = runCatching { other.append(record.copy(resolution = GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED)) }
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf(record), reconciliation.recordsForEffect("effect"))
    }

    @Test
    fun `append and retrieve reconciliation record`() {
        val record = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:1",
            originalEffectId = "effect:123",
            originalWorkKey = "work:456",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = "hash:media",
            originalAttemptAt = 1000L,
            resolvedAt = 2000L,
            resolution = GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
            evidenceType = GroupEffectReconciliation.EvidenceType.UI_READ_VERIFICATION,
            evidenceHash = "hash:evidence",
            detail = "Test reconciliation"
        )
        reconciliation.append(record)
        val records = reconciliation.recordsForEffect("effect:123")
        assertEquals(1, records.size)
        assertEquals("recon:test:1", records[0].reconciliationId)
        assertEquals(GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED, records[0].resolution)
    }

    @Test
    fun `isProvenDelivered returns true when verified delivered`() {
        val record = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:2",
            originalEffectId = "effect:789",
            originalWorkKey = "work:101",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = null,
            originalAttemptAt = 1000L,
            resolvedAt = 2000L,
            resolution = GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
            evidenceType = GroupEffectReconciliation.EvidenceType.OWNER_CONFIRMATION,
            evidenceHash = "hash:evidence",
            detail = "Owner confirmed"
        )
        reconciliation.append(record)
        assertTrue(reconciliation.isProvenDelivered("effect:789"))
        assertFalse(reconciliation.isProvenNotDelivered("effect:789"))
    }

    @Test
    fun `isUnresolved returns true when no records exist`() {
        assertTrue(reconciliation.isUnresolved("effect:nonexistent"))
    }

    @Test
    fun `isUnresolved returns true when insufficient evidence`() {
        val record = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:3",
            originalEffectId = "effect:111",
            originalWorkKey = "work:222",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = null,
            originalAttemptAt = 1000L,
            resolvedAt = 2000L,
            resolution = GroupEffectReconciliation.Resolution.INSUFFICIENT_EVIDENCE,
            evidenceType = GroupEffectReconciliation.EvidenceType.NONE,
            evidenceHash = "hash:evidence",
            detail = "Could not verify"
        )
        reconciliation.append(record)
        assertTrue(reconciliation.isUnresolved("effect:111"))
        assertFalse(reconciliation.isProvenDelivered("effect:111"))
    }

    @Test
    fun `records for different effects are independent`() {
        val record1 = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:4",
            originalEffectId = "effect:200",
            originalWorkKey = "work:300",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = null,
            originalAttemptAt = 1000L,
            resolvedAt = 2000L,
            resolution = GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
            evidenceType = GroupEffectReconciliation.EvidenceType.UI_READ_VERIFICATION,
            evidenceHash = "hash:evidence",
            detail = "Verified"
        )
        reconciliation.append(record1)
        assertTrue(reconciliation.isUnresolved("effect:201"))
        assertFalse(reconciliation.isProvenDelivered("effect:201"))
    }

    @Test
    fun `append only creates new records never mutates existing`() {
        val record1 = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:5",
            originalEffectId = "effect:400",
            originalWorkKey = "work:500",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = null,
            originalAttemptAt = 1000L,
            resolvedAt = 2000L,
            resolution = GroupEffectReconciliation.Resolution.INSUFFICIENT_EVIDENCE,
            evidenceType = GroupEffectReconciliation.EvidenceType.NONE,
            evidenceHash = "hash:evidence",
            detail = "Initial"
        )
        reconciliation.append(record1)
        val record2 = GroupEffectReconciliation.ReconciliationRecord(
            reconciliationId = "recon:test:6",
            originalEffectId = "effect:400",
            originalWorkKey = "work:500",
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            captionHash = "hash:caption",
            mediaHash = null,
            originalAttemptAt = 1000L,
            resolvedAt = 3000L,
            resolution = GroupEffectReconciliation.Resolution.VERIFIED_DELIVERED,
            evidenceType = GroupEffectReconciliation.EvidenceType.UI_READ_VERIFICATION,
            evidenceHash = "hash:evidence2",
            detail = "Updated"
        )
        reconciliation.append(record2)
        val records = reconciliation.recordsForEffect("effect:400")
        assertEquals(2, records.size)
        // Newest first
        assertEquals("recon:test:6", records[0].reconciliationId)
        assertEquals("recon:test:5", records[1].reconciliationId)
        // Original record unchanged
        assertEquals(GroupEffectReconciliation.Resolution.INSUFFICIENT_EVIDENCE, records[1].resolution)
    }
}
