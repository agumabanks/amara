package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OwnerBacklogArchiveTest {
    private lateinit var context: Context
    private val old = SideEffectTransaction("old-key", CapabilityIds.REPLY_WHATSAPP, "Exact customer",
        ContentHashing.hash("Old reply"), null, SideEffectState.UNCERTAIN, 100, 150, "Delivery unknown")
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        context.deleteDatabase("amara_work_queue.db")
        context.getSharedPreferences("owner_backlog_archive", Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun boundedQueriesKeepArchiveFingerprintAndEveryCanonicalReceiptExact() {
        AmaraMemory(context).use { memory ->
            val group = old.copy(idempotencyKey="old-group", capability=CapabilityIds.BROADCAST_GROUP_WHATSAPP)
            val fresh = group.copy(idempotencyKey="new-group", createdAt=300, updatedAt=300, evidence="new")
            val acting = group.copy(idempotencyKey="acting", state=SideEffectState.ACTING)
            val status = old.copy(idempotencyKey="status", capability=CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
            listOf(old,group,fresh,acting,status).forEach { assertTrue(memory.upsertSideEffectTransaction(it)) }
            repeat(50) { index -> memory.upsertSideEffectTransaction(old.copy(idempotencyKey="verified-$index",state=SideEffectState.VERIFIED)) }
            val before=memory.allSideEffectTransactions()
            OwnerBacklogArchive(context).retire(listOf(old,group),200,250)
            assertEquals(2,memory.activeUncertainSideEffectCount())
            assertEquals(listOf(acting,fresh),memory.unresolvedSideEffectTransactions(group.capability))
            assertEquals(2,memory.unresolvedGroupEffectCount(old.target))
            assertTrue(memory.unresolvedSideEffectTransactions(group.capability,"Another group").isEmpty())
            assertEquals(listOf(status),memory.unresolvedSideEffectTransactions(status.capability))
            assertTrue(memory.archivedContentBlocks(old.capability,old.target,old.contentHash))
            assertFalse(memory.archivedContentBlocks(old.capability,"Other",old.contentHash))
            assertEquals(before,memory.allSideEffectTransactions())
        }
    }
    @Test fun dispatchTimesAndLastAttemptAreProjectedWithoutLosingLegacyAccountRules() {
        AmaraMemory(context).use { memory ->
            fun row(key:String,state:SideEffectState,target:String,at:Long) = old.copy(idempotencyKey=key,
                capability=CapabilityIds.POST_YOUTUBE_SHORT,target=target,state=state,createdAt=at,updatedAt=at+1)
            listOf(row("fixed-one",SideEffectState.VERIFIED,"@Exact",10),
                row("daily:slot",SideEffectState.VERIFIED,"@Exact",20),
                row("prefix:daily:slot",SideEffectState.UNCERTAIN,"@Exact",30),
                row("other",SideEffectState.ACTING,"@Other",40),
                row("failed",SideEffectState.FAILED,"@Exact",50)).forEach(memory::upsertSideEffectTransaction)
            assertEquals(listOf(11L),memory.legacyPostingDispatchTimes(CapabilityIds.POST_YOUTUBE_SHORT,"@exact"))
            assertEquals(listOf(11L,41L),memory.legacyPostingDispatchTimes(CapabilityIds.POST_YOUTUBE_SHORT))
            assertEquals(50L,memory.latestSideEffectAttemptAt(CapabilityIds.POST_YOUTUBE_SHORT))
            assertEquals(0L,memory.latestSideEffectAttemptAt(CapabilityIds.POST_TIKTOK))
        }
    }
    @Test fun retirementPersistsWithoutChangingUnknownReceiptAndIsIdempotent() {
        AmaraMemory(context).use { memory ->
            assertTrue(memory.upsertSideEffectTransaction(old))
            assertEquals(1, OwnerBacklogArchive(context).retire(memory.allSideEffectTransactions(), 200, 250))
            assertEquals(old, memory.findSideEffectTransaction(old.idempotencyKey))
            assertTrue(memory.activeSideEffectTransactions().isEmpty())
            assertEquals(0, OwnerBacklogArchive(context).retire(memory.allSideEffectTransactions(), 200, 251))
        }
        AmaraMemory(context).use { memory ->
            assertEquals(listOf(old), memory.allSideEffectTransactions())
            assertTrue(memory.activeSideEffectTransactions().isEmpty())
        }
    }
    @Test fun activeSendsAndNewUncertaintyCannotBeArchived() {
        val effects = listOf(old, old.copy(idempotencyKey="acting", state=SideEffectState.ACTING),
            old.copy(idempotencyKey="verifying", state=SideEffectState.VERIFICATION_PENDING),
            old.copy(idempotencyKey="claimed", state=SideEffectState.CLAIMED),
            old.copy(idempotencyKey="new", createdAt=200), old.copy(idempotencyKey="new-result", updatedAt=200))
        val archive = OwnerBacklogArchive(context)
        assertEquals(1, archive.retire(effects, 200, 250))
        assertEquals(listOf(old), effects.filter(archive::contains))
        assertFalse(archive.contains(old.copy(target="Another customer")))
        assertFalse(archive.contains(old.copy(evidence="Changed receipt")))
    }
    @Test fun archivedSendCannotReplayByOldKeyOrNewKeyButDistinctReplyCanProceed() = runBlocking {
        AmaraMemory(context).use { memory ->
            memory.upsertSideEffectTransaction(old)
            OwnerBacklogArchive(context).retire(listOf(old), 200, 250)
            val runner = SideEffectRunner(SideEffectLedger.from(memory))
            var sends = 0
            suspend fun send(key: String, message: String) = runner.execute(CapabilityIds.REPLY_WHATSAPP, key,
                old.target, message, inputs=mapOf("target" to old.target,"content" to message),
                act={ sends++; true },verify={ VerificationEvidence(true,1.0,"com.whatsapp","delivered",300) })
            assertTrue(send("old-key", "Old reply") is SideEffectOutcome.Uncertain)
            assertTrue(send("new-key", "Old reply") is SideEffectOutcome.Rejected)
            assertEquals(0, sends)
            assertTrue(send("fresh-key", "A different fresh answer") is SideEffectOutcome.Verified)
            assertEquals(1, sends)
            assertEquals(old, memory.findSideEffectTransaction("old-key"))
        }
    }
    @Test fun cleanupClosesOldWorkButPreservesRunningFutureAndQuietHoursInbound() {
        WorkQueue(context).use { queue ->
            val db=queue.writableDatabase
            fun add(key:String,status:String,created:Long=100,notBefore:Long=0,payload:String="{}",deadline:Long?=null) {
                db.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,status,created_at,not_before,deadline) VALUES(?,?,?,?,1,1,0,?,?,?,?)",
                    arrayOf(key,"WHATSAPP","WA_REPLY_INBOUND",payload,status,created,notBefore,deadline))
            }
            add("old-review","NEEDS_REVIEW");add("old-pending","PENDING");add("active","IN_FLIGHT")
            add("effect-active","NEEDS_REVIEW");add("overnight-inbound","PENDING",created=201)
            add("future-wake","PENDING",notBefore=300)
            add("future-slot","PENDING",payload="{\"daily_plan\":\"saved-plan\"}",deadline=400)
            db.execSQL("INSERT INTO inbound_admission_backlog(dedupe_key,item,observed_at) VALUES('old-overflow','{}',100),('new-overflow','{}',201)")
            val counts=queue.retireOwnerBacklog(200,250) { it=="effect-active" }
            assertEquals(WorkQueue.OwnerCleanup(1,1,1),counts)
            fun status(key:String)=db.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf(key)).use {it.moveToFirst();it.getString(0)}
            assertEquals("OWNER_CLOSED",status("old-review"));assertEquals("OWNER_CLOSED",status("old-pending"))
            assertEquals("IN_FLIGHT",status("active"));assertEquals("NEEDS_REVIEW",status("effect-active"))
            listOf("overnight-inbound","future-wake","future-slot").forEach { assertEquals("PENDING",status(it)) }
            assertTrue(InboundAdmissionBacklog.contains(db,"old-overflow"))
            assertEquals(mapOf("waiting" to 1,"needsReview" to 0),InboundAdmissionBacklog.summary(db))
            assertEquals(WorkQueue.OwnerCleanup(0,0,0),queue.retireOwnerBacklog(200,250) { it=="effect-active" })
            assertTrue(queue.isOwnerClosed("old-pending"))
        }
    }
    @Test fun cleanupNeverChangesAnotherChannelsDuplicateBinding() {
        AmaraMemory(context).use { memory ->
            memory.upsertSideEffectTransaction(old)
            OwnerBacklogArchive(context).retire(listOf(old),200,250)
            assertTrue(memory.archivedContentBlocks(old.capability,old.target,old.contentHash))
            assertFalse(memory.archivedContentBlocks(CapabilityIds.POST_TIKTOK,old.target,old.contentHash))
            assertFalse(memory.archivedContentBlocks(old.capability,"Another customer",old.contentHash))
            assertFalse(memory.archivedContentBlocks(old.capability,old.target,"fresh hash"))
        }
    }
    @Test fun statusExecutorIgnoresRetiredUnknownButHoldsNewerOrActiveStatus() {
        AmaraMemory(context).use { memory ->
            val status=old.copy(idempotencyKey="retired-status",capability=CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
            memory.upsertSideEffectTransaction(status)
            assertTrue(WorkExecutor.hasUnresolvedWhatsAppStatus(memory,"new-key"))
            OwnerBacklogArchive(context).retire(listOf(status),200,250)
            assertFalse(WorkExecutor.hasUnresolvedWhatsAppStatus(memory,"new-key"))
            assertEquals(status,memory.findSideEffectTransaction(status.idempotencyKey))
            assertTrue(memory.archivedContentBlocks(status.capability,status.target,status.contentHash))
            val fresh=status.copy(idempotencyKey="new-status",createdAt=300,updatedAt=300)
            memory.upsertSideEffectTransaction(fresh)
            assertTrue(WorkExecutor.hasUnresolvedWhatsAppStatus(memory,"new-key"))
            assertFalse(WorkExecutor.hasUnresolvedWhatsAppStatus(memory,fresh.idempotencyKey))
            val active=status.copy(idempotencyKey="active-status",state=SideEffectState.ACTING)
            memory.upsertSideEffectTransaction(active)
            assertTrue(WorkExecutor.hasUnresolvedWhatsAppStatus(memory,fresh.idempotencyKey))
        }
    }

    @Test fun whatsAppOnlyRetirementLeavesOtherChannelsAndFreshWorkUntouched() {
        WorkQueue(context).use { queue ->
            val db=queue.writableDatabase
            for((key,kind,at) in listOf(Triple("old-wa","WA_REPLY_INBOUND",100),
                Triple("fresh-wa","WA_REPLY_INBOUND",300),Triple("tiktok","TIKTOK_POST_PUBLISH",100)))
                db.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,status,created_at) VALUES(?,?,?,'{}',1,1,0,'PENDING',?)",arrayOf(key,if(kind.startsWith("WA_")) "WHATSAPP" else "TIKTOK",kind,at))
            assertEquals(WorkQueue.OwnerCleanup(0,1,0),queue.retireOwnerBacklog(200,250,whatsAppOnly=true) { false })
            assertTrue(queue.isOwnerClosed("old-wa"))
            assertFalse(queue.isOwnerClosed("fresh-wa"))
            assertFalse(queue.isOwnerClosed("tiktok"))
            assertEquals(WorkQueue.OwnerCleanup(0,0,0),queue.retireOwnerBacklog(200,250,whatsAppOnly=true) { false })
        }
    }
    @Test fun nightlyPromotionalCleanupNeverClosesCustomerRepliesOrInboundOverflow() {
        WorkQueue(context).use { queue ->
            val db=queue.writableDatabase
            for((key,kind) in listOf("old-promo" to "TIKTOK_POST_PUBLISH","old-customer" to "WA_REPLY_INBOUND"))
                db.execSQL("INSERT INTO work_items(dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,status,created_at) VALUES(?,?,?,'{}',1,1,0,'PENDING',100)",arrayOf(key,"WHATSAPP",kind))
            db.execSQL("INSERT INTO inbound_admission_backlog(dedupe_key,item,observed_at) VALUES('old-overflow','{}',100)")
            assertEquals(WorkQueue.OwnerCleanup(0,1,0),queue.retireOwnerBacklog(200,250,promotionalOnly=true) { false })
            assertTrue(queue.isOwnerClosed("old-promo"))
            assertFalse(queue.isOwnerClosed("old-customer"))
            assertEquals(mapOf("waiting" to 1,"needsReview" to 0),InboundAdmissionBacklog.summary(db))
        }
    }

}
