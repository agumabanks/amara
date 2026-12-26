package co.sanaa.agent.actions

import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.work.WorkQueue
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BoundMediaCleanupPolicyTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var memory: AmaraMemory
    private lateinit var queue: WorkQueue
    private lateinit var root: File
    private lateinit var policy: BoundMediaCleanupPolicy

    @Before fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        memory = AmaraMemory(context)
        queue = WorkQueue(context)
        root = temp.newFolder()
        policy = BoundMediaCleanupPolicy(root, memory, queue)
    }

    @After fun tearDown() {
        queue.close()
        memory.close()
    }

    private fun row(key: String, status: String = "COMPLETED", payload: String = "{}", kind: String = "TIKTOK_POST_PUBLISH") {
        val arguments = arrayOf(key, kind, payload, status)
        queue.writableDatabase.execSQL("INSERT OR REPLACE INTO work_items (dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES (?, 'TIKTOK', ?, ?, 1, 1, 1, 1, ?)",
            arguments)
    }

    private fun binding(key: String, state: SideEffectState = SideEffectState.VERIFIED, status: String = "COMPLETED", bytes: ByteArray = byteArrayOf(1, 2, 3), video: Boolean = false): File {
        val caption = "Test caption $key"
        row(key, status, org.json.JSONObject().put("caption", caption).toString())
        assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction(key, CapabilityIds.POST_TIKTOK, "tiktok",
            ContentHashing.hash("$caption\nmedia-sha256:${BoundTikTokMedia.sha256(bytes)}"), null, state, 1L, 1L, "test")))
        return BoundTikTokMedia.prepare(File(root, if (video) "tiktok-bound-video" else "tiktok-bound-media"), key,
            extension = if (video) "mp4" else "jpg") { bytes }
    }

    private fun ids(preview: Map<String, Any> = policy.previewMediaCleanup()): List<String> =
        (preview.getValue("candidates") as List<*>).map { (it as Map<*, *>)["id"] as String }

    @Test fun closedUndispatchedPreparationReclaimedButActiveUnknownAndSharedStay() {
        fun prepared(key:String,status:String="COMPLETED",bytes:ByteArray=byteArrayOf(41)):File {
            row(key,status,org.json.JSONObject().put("caption","caption").put("shop_scope","328:41").toString())
            return BoundTikTokMedia.prepare(File(root,"tiktok-bound-video"),key,extension="mp4") { bytes }
        }
        val closed=prepared("closed")
        val active=prepared("active","PENDING",byteArrayOf(42))
        val unknown=prepared("unknown-prepared",bytes=byteArrayOf(43))
        assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction("unknown-prepared",CapabilityIds.POST_TIKTOK,"tiktok","hash",null,SideEffectState.UNCERTAIN,1,1,"")))
        val shared=prepared("shared",bytes=byteArrayOf(44))
        prepared("shared-active","PENDING",byteArrayOf(44))
        assertEquals(1L,policy.reclaimClosedPreparations(closed.parentFile!!))
        assertFalse(closed.exists());assertTrue(active.exists());assertTrue(unknown.exists());assertTrue(shared.exists())
        assertEquals(1,memory.allSideEffectTransactions().size)
    }

    @Test fun closedOriginalShortWithoutLedgerReclaimedAndPrunedBindingRetained() {
        val key="youtube-original:test"
        row(key,payload=org.json.JSONObject().put("catalogue_cycle",true).put("source_post_key",key).toString(),kind="YOUTUBE_SHORT_PUBLISH")
        val file=BoundTikTokMedia.prepare(File(root,"youtube-bound-video"),key,extension="mp4") { byteArrayOf(46) }
        val orphan=BoundTikTokMedia.prepare(file.parentFile!!,"pruned",extension="mp4") { byteArrayOf(47) }
        assertEquals(1L,policy.reclaimClosedPreparations(file.parentFile!!))
        assertFalse(file.exists());assertTrue(orphan.exists())
    }

    @Test fun oldSharedVerifiedAndFailedMediaReclaimedAfterQueuePruning() {
        val file=binding("shared-old-verified",bytes=byteArrayOf(61),video=true)
        binding("shared-old-failed",state=SideEffectState.FAILED,bytes=byteArrayOf(61),video=true)
        val now=System.currentTimeMillis()
        file.setLastModified(now-172_800_000L)
        queue.writableDatabase.execSQL("DELETE FROM work_items")
        assertEquals(1,policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(file.exists());assertEquals(2,memory.allSideEffectTransactions().size)
    }

    @Test fun oldMediaWithRecentReceiptsCannotUseTheCleanupBudget() {
        val now = 1_800_000_000_000L
        val recentReceipts = (1..4).map { i ->
            val key = "recent-receipt-$i"
            val file = binding(key, bytes = byteArrayOf(i.toByte()))
            memory.writableDatabase.execSQL("UPDATE side_effect_transactions SET updated_at=? WHERE idempotency_key=?",
                arrayOf(now - 3_600_000L, key))
            assertTrue(file.setLastModified(now - 3 * 86_400_000L))
            file
        }
        val eligible = binding("eligible-receipt", bytes = byteArrayOf(21))
        assertTrue(eligible.setLastModified(now - 2 * 86_400_000L))

        assertEquals(1, policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(eligible.exists())
        assertTrue(recentReceipts.all { it.exists() })
    }

    @Test fun automaticCleanupReclaimsOnlyObsoletePreparationAndOcrCaptures() {
        val now = 1_800_000_000_000L
        val old = now - 8 * 86_400_000L
        val directory = File(root, "evidence/screenshots").apply { mkdirs() }
        fun capture(timestamp: Long, label: String, modified: Long = timestamp) =
            File(directory, "${timestamp}_$label.png").apply {
                writeBytes(byteArrayOf(1, 2, 3))
                assertTrue(setLastModified(modified))
            }

        val duplicate = capture(old, "tiktok_composer_0123456789ab")
        val latest = capture(old + 1000, "tiktok_composer_0123456789ab")
        val ocr = capture(old, "local_text")
        val current = capture(now, "local_text")
        val restored = capture(old + 1000, "local_text", now)
        val unconfirmed = capture(old, "tiktok_story_unconfirmed")
        val policyNotice = capture(old, "youtube_policy_notice")
        val unique = capture(old, "tiktok_story_composer_ab0123456789")

        val result = policy.reclaimOldVerified(now)
        assertEquals(2, result["obsoleteCaptureCount"])
        assertEquals(6L, result["reclaimedBytes"])
        assertFalse(duplicate.exists())
        assertFalse(ocr.exists())
        assertTrue(listOf(latest, current, restored, unconfirmed, policyNotice, unique).all { it.exists() })
        assertEquals(0L, policy.reclaimOldVerified(now)["reclaimedBytes"])
    }

    @Test fun periodicCleanupRetainsRecentUncertainAndPendingMedia() {
        val old = binding("old-verified")
        val recent = binding("recent", bytes = byteArrayOf(4))
        val unknown = binding("unknown", SideEffectState.UNCERTAIN, bytes = byteArrayOf(5))
        val pending = binding("pending", status = "PENDING", bytes = byteArrayOf(6))
        val now = System.currentTimeMillis()
        listOf(old, unknown, pending).forEach { assertTrue(it.setLastModified(now - 172_800_000L)) }
        assertEquals(1, policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(old.exists())
        assertTrue(recent.exists()); assertTrue(unknown.exists()); assertTrue(pending.exists())
        assertEquals(4, memory.allSideEffectTransactions().size)
    }

    @Test fun oldVerifiedReceiptSurvivesPrunedQueueButPendingReferencesStillPreventCleanup() {
        val old=binding("pruned");val held=binding("referenced",bytes=byteArrayOf(8))
        val unknown=binding("pruned-unknown",SideEffectState.UNCERTAIN,bytes=byteArrayOf(9))
        val now=System.currentTimeMillis()
        listOf(old,held,unknown).forEach { it.setLastModified(now-172_800_000L) }
        queue.writableDatabase.execSQL("DELETE FROM work_items")
        row("active",status="PENDING",payload=org.json.JSONObject().put("media",held.nameWithoutExtension).toString())
        assertEquals(1,policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(old.exists());assertTrue(held.exists());assertTrue(unknown.exists())
        assertEquals(3,memory.allSideEffectTransactions().size)
    }

    @Test fun previewDoesNotDeleteAndConfirmationPreservesBindingAndPermanentTombstone() {
        val file = binding("post")
        val preview = policy.previewMediaCleanup()
        assertEquals(3L, preview["totalReclaimableBytes"])
        assertEquals(4, (preview["stores"] as List<*>).size)
        assertTrue(file.exists())
        assertEquals(mapOf<String, Any>("reclaimedBytes" to 3L, "removedCount" to 1), policy.confirmMediaCleanup(ids(preview)))
        assertFalse(file.exists())
        val hash = BoundTikTokMedia.sha256("post".toByteArray())
        assertTrue(File(file.parentFile, "$hash.binding").exists())
        assertTrue(File(file.parentFile, "$hash.reclaimed").exists())
        BoundTikTokMedia.prepare(file.parentFile!!, "new-post") { byteArrayOf(1, 2, 3) }
        assertThrows(IllegalStateException::class.java) { BoundTikTokMedia.prepare(file.parentFile!!, "post") { error("No rebind") } }
        assertEquals(1, memory.allSideEffectTransactions().size)
        assertEquals("COMPLETED", queue.withMediaCleanupReferences { it.single().status })
    }

    @Test fun everyPreactingOrUncertainStateIsRetainedEvenWhenOwnerClosed() {
        SideEffectState.entries.filter { it !in setOf(SideEffectState.VERIFIED, SideEffectState.FAILED, SideEffectState.CANCELLED, SideEffectState.EXPIRED) }.forEachIndexed { i, state ->
            binding("state-$state", state, "OWNER_CLOSED", byteArrayOf(i.toByte()))
        }
        assertTrue(ids().isEmpty())
    }

    @Test fun activeQueueStatusesProtectSafeLedgerMedia() {
        listOf("PENDING", "IN_FLIGHT", "NEEDS_REVIEW").forEachIndexed { i, status ->
            binding("queue-$status", status = status, bytes = byteArrayOf(i.toByte()))
        }
        assertTrue(ids().isEmpty())
    }

    @Test fun safeTerminalStatesAndVideoAreEligible() {
        listOf(SideEffectState.VERIFIED, SideEffectState.FAILED, SideEffectState.CANCELLED, SideEffectState.EXPIRED).forEachIndexed { i, state ->
            binding("safe-$state", state, "OWNER_CLOSED", byteArrayOf(i.toByte()), video = i == 0)
        }
        assertEquals(4, ids().size)
    }

    @Test fun unknownBindingAndSharedDigestProtectMedia() {
        val file = binding("known")
        BoundTikTokMedia.prepare(file.parentFile!!, "unknown") { file.readBytes() }
        assertTrue(ids().isEmpty())
        assertTrue(file.exists())
    }

    @Test fun sharedSafeDigestIsCountedAndRemovedOnlyOnce() {
        binding("first")
        binding("second")
        val preview = policy.previewMediaCleanup()
        assertEquals(1, ids(preview).size)
        assertEquals(3L, preview["totalReclaimableBytes"])
        assertEquals(1, policy.confirmMediaCleanup(ids(preview) + ids(preview))["removedCount"])
    }

    @Test fun missingQueueOrLedgerAndUnboundFilesRemain() {
        val file = binding("missing-queue")
        queue.writableDatabase.delete("work_items", null, null)
        BoundTikTokMedia.prepare(file.parentFile!!, "no-ledger") { byteArrayOf(4) }
        File(file.parentFile, BoundTikTokMedia.sha256(byteArrayOf(5)) + ".jpg").writeBytes(byteArrayOf(5))
        assertTrue(ids().isEmpty())
    }

    @Test fun corruptManifestBlocksStoreAndUnknownQueueStatusFailsClosed() {
        val file = binding("post")
        val manifest = File(file.parentFile, BoundTikTokMedia.sha256("bad".toByteArray()) + ".binding")
        manifest.writeText("corrupt")
        assertTrue(ids().isEmpty())
        manifest.delete()
        queue.writableDatabase.execSQL("UPDATE work_items SET status='UNKNOWN'")
        assertThrows(IllegalStateException::class.java) { policy.previewMediaCleanup() }
        assertTrue(file.exists())
    }

    @Test fun corruptQueueAndLedgerFailClosed() {
        val file = binding("post")
        queue.writableDatabase.execSQL("UPDATE work_items SET payload='broken'")
        assertThrows(org.json.JSONException::class.java) { policy.previewMediaCleanup() }
        queue.writableDatabase.execSQL("UPDATE work_items SET payload='{}'")
        memory.writableDatabase.execSQL("UPDATE side_effect_transactions SET content_hash='broken'")
        assertTrue(ids().isEmpty())
        assertTrue(file.exists())
    }

    @Test fun legitimateBlankTargetLedgerRowsDoNotAbortPreview() {
        val file = binding("post")
        assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction("owner-login", "account_login", "",
            "", null, SideEffectState.VERIFIED, 1L, 1L, "test")))
        assertEquals(1, ids().size)
        assertTrue(file.exists())
    }

    @Test fun provenNeverDispatchedFailuresAreReclaimable() {
        val file = binding("failed-post", SideEffectState.FAILED, "COMPLETED")
        val preview = policy.previewMediaCleanup()
        assertEquals(3L, preview["totalReclaimableBytes"])
        assertEquals(mapOf<String, Any>("reclaimedBytes" to 3L, "removedCount" to 1), policy.confirmMediaCleanup(ids(preview)))
        assertFalse(file.exists())
    }

    @Test fun uncertainPublicationEvidenceStaysProtected() {
        val file = binding("uncertain-post", SideEffectState.UNCERTAIN, "COMPLETED")
        assertTrue(ids().isEmpty())
        assertTrue(file.exists())
    }

    @Test fun confirmationRejectsForgedReplayedRestartedAndStaleApprovals() {
        val file = binding("post")
        assertEquals(0, policy.confirmMediaCleanup(listOf(file.absolutePath))["removedCount"])
        val selected = ids()
        assertEquals(0, BoundMediaCleanupPolicy(root, memory, queue).confirmMediaCleanup(selected)["removedCount"])
        queue.requeue("post", 0, 1)
        assertEquals(0, policy.confirmMediaCleanup(selected)["removedCount"])
        queue.complete("post")
        assertEquals(0, policy.confirmMediaCleanup(selected)["removedCount"])
        assertTrue(file.exists())
    }

    @Test fun confirmationRechecksNewSharedBindingAndMediaIntegrity() {
        val file = binding("post")
        val selected = ids()
        BoundTikTokMedia.prepare(file.parentFile!!, "unknown") { file.readBytes() }
        assertEquals(0, policy.confirmMediaCleanup(selected)["removedCount"])
        File(file.parentFile, BoundTikTokMedia.sha256("unknown".toByteArray()) + ".binding").delete()
        val next = ids()
        file.writeBytes(byteArrayOf(9, 9, 9))
        assertEquals(0, policy.confirmMediaCleanup(next)["removedCount"])
    }

    @Test fun activeIndirectPayloadReferenceProtectsMedia() {
        binding("post")
        row("story", "PENDING", "{\"source_post_key\":\"post\"}", "TIKTOK_STORY_PUBLISH")
        assertTrue(ids().isEmpty())
    }

    @Test fun pendingAtomicFilesAndSymlinksAreNeverCandidates() {
        val file = binding("post")
        val partial = File(file.parentFile, "${file.name}.new")
        partial.writeBytes(byteArrayOf(1))
        assertTrue(ids().isEmpty())
        partial.delete()
        val outside = temp.newFile()
        java.nio.file.Files.createSymbolicLink(File(file.parentFile, "untrusted").toPath(), outside.toPath())
        assertTrue(ids().isEmpty())
    }

    @Test fun mismatchedLedgerHashAndCaptionCannotAuthorizeDeletion() {
        val file = binding("post")
        val selected = ids()
        assertEquals(1, selected.size)
        memory.writableDatabase.execSQL("UPDATE side_effect_transactions SET content_hash=?",
            arrayOf(ContentHashing.hash("other-content")))
        assertEquals(0, policy.confirmMediaCleanup(selected)["removedCount"])
        assertTrue(ids().isEmpty())
        memory.writableDatabase.execSQL("UPDATE side_effect_transactions SET content_hash=?",
            arrayOf(ContentHashing.hash("Test caption post\nmedia-sha256:${file.nameWithoutExtension}")))
        assertEquals(1, ids().size)
        queue.writableDatabase.execSQL("UPDATE work_items SET payload='{\"caption\":\"changed\"}'")
        assertTrue(ids().isEmpty())
        assertTrue(file.exists())
    }

    @Test fun terminalIndirectReferencesWithoutLedgerStayProtected() {
        val file = binding("post")
        row("unknown-reference", "OWNER_CLOSED", "{\"source_post_key\":\"post\"}")
        assertTrue(ids().isEmpty())
        queue.complete("unknown-reference")
        assertTrue(ids().isEmpty())
        assertTrue(file.exists())
    }

    @Test fun retiredPhotoBindingCannotRebindAsVideo() {
        binding("post")
        assertEquals(1, policy.confirmMediaCleanup(ids())["removedCount"])
        assertThrows(IllegalStateException::class.java) {
            BoundTikTokMedia.prepare(File(root, "tiktok-bound-video"), "post", extension = "mp4") {
                error("Retired binding must never download")
            }
        }
    }

    @Test fun prepareAndCleanupAreSerialized() {
        val file = binding("post")
        val selected = ids()
        val entered = java.util.concurrent.CountDownLatch(1)
        val release = java.util.concurrent.CountDownLatch(1)
        val executor = java.util.concurrent.Executors.newFixedThreadPool(2)
        try {
            val prepare = executor.submit<File> {
                BoundTikTokMedia.prepare(file.parentFile!!, "new-sharer") {
                    entered.countDown()
                    check(release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                    byteArrayOf(1, 2, 3)
                }
            }
            assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS))
            val confirm = executor.submit<Map<String, Any>> { policy.confirmMediaCleanup(selected) }
            assertFalse(confirm.isDone)
            release.countDown()
            prepare.get(10, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(0, confirm.get(10, java.util.concurrent.TimeUnit.SECONDS)["removedCount"])
            assertTrue(file.exists())
        } finally {
            release.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun trustedRootAliasWorksWithoutFollowingChildLinks() {
        binding("post")
        val alias = File(temp.root, "alias")
        java.nio.file.Files.createSymbolicLink(alias.toPath(), root.toPath())
        val aliased = BoundMediaCleanupPolicy(alias, memory, queue)
        assertEquals(1, ids(aliased.previewMediaCleanup()).size)
    }

    @Test fun autoReclaimFreesTerminalSafeMediaOldestFirst() {
        val older = binding("older", bytes = byteArrayOf(1, 2, 3))
        val newer = binding("newer", bytes = byteArrayOf(4, 5, 6, 7))
        older.setLastModified(1_000_000L)
        newer.setLastModified(2_000_000L)
        val store = older.parentFile!!
        assertEquals(3L, policy.autoReclaimSpace(store, 3))
        assertFalse(older.exists())
        assertTrue(newer.exists())
        assertTrue(File(store, BoundTikTokMedia.sha256("older".toByteArray()) + ".reclaimed").exists())
        val previewAfter = policy.previewMediaCleanup()
        assertEquals(1, ids(previewAfter).size)
    }

    @Test fun autoReclaimNeverTouchesUnprovenMediaOrOtherStores() {
        val uncertain = binding("uncertain-auto", SideEffectState.UNCERTAIN, "COMPLETED")
        assertEquals(0L, policy.autoReclaimSpace(uncertain.parentFile!!, 3))
        assertTrue(uncertain.exists())
        assertThrows(IllegalArgumentException::class.java) {
            policy.autoReclaimSpace(File(root, "unmanaged-media"), 3)
        }
    }

    @Test fun fullStorePrepareReclaimsProvenEvidenceThenWrites() {
        // Media must exceed 64 bytes: reclaim deletes media but retains its
        // manifest and adds a 64-byte tombstone, so tiny files reclaim net-negative.
        val old = binding("old", bytes = ByteArray(100) { 7 })
        val store = old.parentFile!!
        val writes = store.listFiles()!!.sumOf { it.length() }
        assertThrows(BoundTikTokMedia.MediaStoreFullException::class.java) {
            BoundTikTokMedia.prepare(store, "fresh", storeLimitBytes = writes + 2, maxBytes = 10) { byteArrayOf(9, 9, 9) }
        }
        val prepared = BoundTikTokMedia.prepare(store, "fresh", storeLimitBytes = writes + 2, maxBytes = 10,
            reclaimSpace = { dir, needed -> policy.autoReclaimSpace(dir, needed) }) { byteArrayOf(9, 9, 9) }
        assertTrue(prepared.exists())
        assertFalse(old.exists())
    }

    @Test fun fullStoreWithoutProvenEvidenceStaysBlocked() {
        val guarded = binding("guarded", SideEffectState.UNCERTAIN, "COMPLETED", byteArrayOf(1, 2, 3))
        val store = guarded.parentFile!!
        val writes = store.listFiles()!!.sumOf { it.length() }
        assertThrows(BoundTikTokMedia.MediaStoreFullException::class.java) {
            BoundTikTokMedia.prepare(store, "fresh", storeLimitBytes = writes + 2, maxBytes = 10,
                reclaimSpace = { dir, needed -> policy.autoReclaimSpace(dir, needed) }) { byteArrayOf(9, 9, 9) }
        }
        assertTrue(guarded.exists())
    }
    @Test fun originalYouTubeCleanupRequiresItsOwnVerifiedUploadProofAndProtectsUnknown() {
        fun youtube(key:String,state:SideEffectState,media:ByteArray):File {
            val digest=BoundTikTokMedia.sha256(media)
            val payload=org.json.JSONObject().put("caption","Caption").put("ad",org.json.JSONObject().put("headline","Title"))
                .put("youtube_channel","@soko24-co").put("bound_media_sha256",digest).put("upload_media_sha256",digest)
            row(key,payload=payload.toString(),kind="YOUTUBE_SHORT_PUBLISH")
            assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction(key,CapabilityIds.POST_YOUTUBE_SHORT,"@soko24-co",
                ContentHashing.hash("Title\nCaption\n$digest"),null,state,1,1,"test")))
            return BoundTikTokMedia.prepare(File(root,"youtube-bound-video"),key,extension="mp4") { media }
        }
        val verified=youtube("youtube-original:verified",SideEffectState.VERIFIED,byteArrayOf(22))
        val unknown=youtube("youtube-original:unknown",SideEffectState.UNCERTAIN,byteArrayOf(23))
        val mismatch=youtube("youtube-original:mismatch",SideEffectState.VERIFIED,byteArrayOf(24))
        queue.writableDatabase.execSQL("UPDATE work_items SET payload='{}' WHERE dedupe_key='youtube-original:mismatch'")
        val now=System.currentTimeMillis()
        listOf(verified,unknown,mismatch).forEach { it.setLastModified(now-172_800_000L) }
        assertEquals(1,policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(verified.exists());assertTrue(unknown.exists());assertTrue(mismatch.exists())
        assertEquals(3,memory.allSideEffectTransactions().size)
    }

    @Test fun whatsappGroupAndVideoStatusCleanupRequireVerifiedCaptionMediaAndClosedReferences() {
        fun whatsapp(key:String,status:Boolean,state:SideEffectState,media:ByteArray):File {
            val digest=BoundTikTokMedia.sha256(media)
            val payload=org.json.JSONObject().put("message","Caption").put("ad",org.json.JSONObject().put("format",if(status) "video" else "photo"))
            val target=if(status) "status" else "Business Center Uganda"
            if(status) payload.put("status_media",true) else payload.put("group_target",target)
            row(key,payload=payload.toString(),kind="WA_BROADCAST")
            assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction(key,if(status) CapabilityIds.POST_WHATSAPP_MEDIA_STATUS else CapabilityIds.BROADCAST_GROUP_WHATSAPP,target,
                ContentHashing.hash("Caption\n${if(status) "video" else "photo"}-sha256:$digest"),null,state,1,1,"test")))
            return BoundTikTokMedia.prepare(File(root,"whatsapp-bound-media"),key,extension=if(status) "mp4" else "jpg") { media }
        }
        val group=whatsapp("group",false,SideEffectState.VERIFIED,byteArrayOf(31))
        val status=whatsapp("status",true,SideEffectState.VERIFIED,byteArrayOf(32))
        val unknown=whatsapp("unknown",true,SideEffectState.UNCERTAIN,byteArrayOf(33))
        val held=whatsapp("held",false,SideEffectState.VERIFIED,byteArrayOf(34))
        queue.writableDatabase.execSQL("UPDATE work_items SET status='NEEDS_REVIEW' WHERE dedupe_key='held'")
        val now=System.currentTimeMillis();listOf(group,status,unknown,held).forEach { it.setLastModified(now-172_800_000L) }
        assertEquals(2,policy.reclaimOldVerified(now)["removedCount"])
        assertFalse(group.exists());assertFalse(status.exists());assertTrue(unknown.exists());assertTrue(held.exists())
        assertEquals(4,memory.allSideEffectTransactions().size)
    }

    @Test fun neverDispatchedOriginalPreparationReleasesOnlyItsUniqueBinding() {
        val key="youtube-original:unused"
        val payload=org.json.JSONObject().put("catalogue_cycle",true).put("source_post_key",key)
        row(key,status="IN_FLIGHT",payload=payload.toString(),kind="YOUTUBE_SHORT_PUBLISH")
        val file=BoundTikTokMedia.prepare(File(root,"youtube-bound-video"),key,extension="mp4") { byteArrayOf(41) }
        assertTrue(policy.releaseUnusedOriginal(key,file))
        assertFalse(file.exists())
        assertTrue(File(file.parentFile,BoundTikTokMedia.sha256(key.toByteArray())+".reclaimed").exists())
    }
    @Test fun originalPreparationWithAnyReceiptOrSharedBindingNeverReleases() {
        val key="youtube-original:shared";val media=byteArrayOf(42)
        row(key,status="IN_FLIGHT",payload=org.json.JSONObject().put("catalogue_cycle",true).put("source_post_key",key).toString(),kind="YOUTUBE_SHORT_PUBLISH")
        val file=BoundTikTokMedia.prepare(File(root,"youtube-bound-video"),key,extension="mp4") { media }
        val other="youtube-original:other"
        BoundTikTokMedia.prepare(file.parentFile!!,other,extension="mp4") { media }
        assertFalse(policy.releaseUnusedOriginal(key,file));assertTrue(file.exists())
        val unique="youtube-original:uncertain"
        row(unique,status="IN_FLIGHT",payload=org.json.JSONObject().put("catalogue_cycle",true).put("source_post_key",unique).toString(),kind="YOUTUBE_SHORT_PUBLISH")
        val protected=BoundTikTokMedia.prepare(file.parentFile!!,unique,extension="mp4") { byteArrayOf(43) }
        memory.upsertSideEffectTransaction(SideEffectTransaction(unique,CapabilityIds.POST_YOUTUBE_SHORT,"@soko24-co","hash",null,SideEffectState.UNCERTAIN,1,1,"test"))
        assertFalse(policy.releaseUnusedOriginal(unique,protected));assertTrue(protected.exists())
    }

    @Test fun authorizedRetentionReclaimsOldOrphanButPreservesActiveAndUnarchivedUnknown() {
        RuntimeEnvironment.getApplication().getSharedPreferences("nightly_doctor",0).edit().putBoolean("all_channel_backlog_cleanup",true).commit()
        val store=File(root,"tiktok-bound-video")
        val orphan=BoundTikTokMedia.prepare(store,"pruned-preparation",extension="mp4") { byteArrayOf(71) }
        val pending=BoundTikTokMedia.prepare(store,"active-preparation",extension="mp4") { byteArrayOf(72) }
        row("active-preparation",status="PENDING")
        val uncertain=binding("unarchived",state=SideEffectState.UNCERTAIN,bytes=byteArrayOf(73),video=true)
        val now=System.currentTimeMillis()
        listOf(orphan,pending,uncertain).forEach { it.setLastModified(now-8*86_400_000L) }
        assertEquals(1L,policy.reclaimRetiredStorage(now))
        assertFalse(orphan.exists());assertTrue(pending.exists());assertTrue(uncertain.exists())
        assertTrue(File(store,BoundTikTokMedia.sha256("pruned-preparation".toByteArray())+".reclaimed").exists())
    }
    @Test fun retiredUnknownMediaCanExpireWithoutChangingItsReceipt() {
        val context=RuntimeEnvironment.getApplication()
        context.getSharedPreferences("nightly_doctor",0).edit().putBoolean("all_channel_backlog_cleanup",true).commit()
        val file=binding("retired",state=SideEffectState.UNCERTAIN,bytes=byteArrayOf(74),video=true)
        val now=System.currentTimeMillis();file.setLastModified(now-2*86_400_000L)
        co.sanaa.agent.core.OwnerBacklogArchive(context).retire(memory.allSideEffectTransactions(),now-86_400_000L,now)
        assertEquals(1L,policy.reclaimRetiredStorage(now))
        assertFalse(file.exists());assertEquals(SideEffectState.UNCERTAIN,memory.findSideEffectTransaction("retired")!!.state)
    }
    @Test fun retainedStorageUsesBoundedBatchesAndStableHashEncoding() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",BoundTikTokMedia.sha256("abc".toByteArray()))
        RuntimeEnvironment.getApplication().getSharedPreferences("nightly_doctor",0).edit().putBoolean("all_channel_backlog_cleanup",true).commit()
        val now=System.currentTimeMillis();val store=File(root,"tiktok-bound-video")
        val files=(1..7).map { n -> BoundTikTokMedia.prepare(store,"orphan-$n",extension="mp4") { byteArrayOf(n.toByte()) }.also { it.setLastModified(now-8*86_400_000L) } }
        assertEquals(4L,policy.reclaimRetiredStorage(now));assertEquals(3,files.count { it.exists() })
        assertEquals(3L,policy.reclaimRetiredStorage(now));assertTrue(files.none { it.exists() })
    }
    @Test fun normalizedContentHashesRetainTheirLegacyIdentity() {
        val values=listOf("  Hello   WORLD  ","📷 Exact caption\nsecond line","receipt-key:328:41","", "éclair")
        for(value in values) {
            val legacy=java.security.MessageDigest.getInstance("SHA-256").digest(ContentHashing.normalize(value).toByteArray()).joinToString("") { "%02x".format(it) }
            assertEquals(legacy,ContentHashing.hash(value))
        }
    }
}
