package co.sanaa.agent.actions

import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.work.WorkQueue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class BoundMediaCleanupPolicy(
    private val root: File,
    private val memory: AmaraMemory,
    private val queue: WorkQueue,
) {
    private data class Candidate(
        val store: String,
        val file: File,
        val digest: String,
        val bytes: Long,
        val bindings: List<String>,
        val fingerprint: String,
    )

    private data class Snapshot(val stores: List<Map<String, Any>>, val candidates: List<Candidate>)

    private val approvals = mutableMapOf<String, Candidate>()
    private val storeNames = listOf("tiktok-bound-media", "tiktok-bound-video", "youtube-bound-video", "whatsapp-bound-media")
    private val hashPattern = Regex("[a-f0-9]{64}")
    private val safeStates = setOf(SideEffectState.VERIFIED, SideEffectState.FAILED, SideEffectState.CANCELLED, SideEffectState.EXPIRED)
    // Proven non-publication outcomes: the attempt never dispatched an external
    // trigger, so its prepared media is not publication evidence. VERIFIED and
    // UNCERTAIN states are excluded; publication history stays protected.
    private val failureStates = setOf(SideEffectState.FAILED, SideEffectState.CANCELLED, SideEffectState.EXPIRED)
    private val terminalQueueStates = setOf("COMPLETED", "OWNER_CLOSED")
    private val queueStates = terminalQueueStates + setOf("PENDING", "IN_FLIGHT", "NEEDS_REVIEW")

    fun previewMediaCleanup(): Map<String, Any> = synchronized(BoundTikTokMedia) {
        approvals.clear()
        withReferences { transactions, rows ->
            val snapshot = snapshot(transactions, rows)
            val candidates = snapshot.candidates.map { candidate ->
                val id = UUID.randomUUID().toString()
                approvals[id] = candidate
                mapOf("id" to id, "store" to candidate.store, "bytes" to candidate.bytes)
            }
            mapOf("stores" to snapshot.stores, "candidates" to candidates,
                "totalReclaimableBytes" to snapshot.candidates.sumOf { it.bytes })
        }
    }

    fun confirmMediaCleanup(candidateIds: List<String>): Map<String, Any> = synchronized(BoundTikTokMedia) {
        require(candidateIds.size <= 1000 && candidateIds.all { it.isNotBlank() }) { "Invalid media cleanup selection" }
        val selected = candidateIds.distinct().mapNotNull { approvals[it] }
        approvals.clear()
        if (selected.isEmpty()) return@synchronized mapOf<String, Any>("reclaimedBytes" to 0L, "removedCount" to 0)
        withReferences { transactions, rows ->
            val current = snapshot(transactions, rows).candidates.associateBy { it.fingerprint }
            var reclaimedBytes = 0L
            var removedCount = 0
            for (approved in selected) {
                val candidate = current[approved.fingerprint] ?: continue
                if (BoundTikTokMedia.reclaim(candidate.file.parentFile!!, candidate.file, candidate.bindings, candidate.digest)) {
                    reclaimedBytes += candidate.bytes
                    removedCount++
                }
            }
            mapOf<String, Any>("reclaimedBytes" to reclaimedBytes, "removedCount" to removedCount)
        }
    }

    /**
     * Free provably-terminal publication evidence without waiting for owner
     * confirmation; publishing stays blocked for hours otherwise. Identical safety
     * proof as the owner-confirmed flow: a file leaves only when every binding maps
     * to a transaction in a terminal safe state and every referencing queue row is
     * closed. Reclaims oldest evidence first; the newest stays available for review.
     */
    fun autoReclaimSpace(directory: File, neededBytes: Long): Long = synchronized(BoundTikTokMedia) {
        require(directory.name in storeNames) { "Automatic reclaim only applies to TikTok media stores" }
        require(neededBytes in 1..8 * AdaptiveMediaStorage.GIB) { "Invalid reclaim request" }
        withReferences { transactions, rows ->
            val candidates = snapshot(transactions, rows, archivedVerifiedCutoff = System.currentTimeMillis() - 86_400_000L).candidates
                .sortedWith(compareBy<Candidate> { if(it.store == directory.name) 0 else 1 }.thenBy { it.file.lastModified() })
            var freed = 0L
            for(name in listOf("tiktok-bound-video", "youtube-bound-video")) {
                if(freed < neededBytes) freed += reclaimClosedPreparations(File(root,name), neededBytes - freed)
            }
            for (candidate in candidates) {
                if (freed >= neededBytes) break
                if (BoundTikTokMedia.reclaim(candidate.file.parentFile!!, candidate.file, candidate.bindings, candidate.digest)) {
                    freed += candidate.bytes
                }
            }
            val cache = File(root, "amara-creative-library")
            if(freed < neededBytes && cache.isDirectory) freed += ReusableCreativeCache.reclaim(cache, neededBytes - freed)
            freed
        }
    }

    /** Reclaim only closed preparation whose exact key never entered the effect ledger.
     * Pruned, active, shared and legacy-ledger bindings remain protected. */
    fun reclaimClosedPreparations(directory: File, neededBytes: Long = Long.MAX_VALUE): Long = synchronized(BoundTikTokMedia) {
        require(directory.name in setOf("tiktok-bound-video", "youtube-bound-video"))
        withReferences { transactions, rows ->
            val store = File(root.canonicalFile, directory.name)
            if (directory.canonicalFile != store || !store.isDirectory) return@withReferences 0L
            val files = checkNotNull(store.listFiles()).toList()
            val bindings = files.filter { it.extension == "binding" }
            var freed = 0L
            for (row in rows.filter { it.status in terminalQueueStates }) {
                if (freed >= neededBytes) break
                val original = if(directory.name == "youtube-bound-video") row.kind == "YOUTUBE_SHORT_PUBLISH" &&
                    row.key.startsWith("youtube-original:") && JSONObject(row.payload).optBoolean("catalogue_cycle") &&
                    JSONObject(row.payload).optString("source_post_key") == row.key
                    else row.kind == "TIKTOK_POST_PUBLISH" && JSONObject(row.payload).optString("caption").isNotBlank() &&
                        JSONObject(row.payload).optString("shop_scope").matches(Regex("[1-9][0-9]*:[1-9][0-9]*"))
                if (!original || transactions.any { it.idempotencyKey == row.key ||
                    it.idempotencyKey == co.sanaa.agent.core.Redactor.redact(row.key) }) continue
                val hash = BoundTikTokMedia.sha256(row.key.toByteArray())
                val binding = bindings.singleOrNull { it.name == "$hash.binding" } ?: continue
                if(binding.canonicalFile != binding.absoluteFile || binding.length()!=64L) continue
                val digest = binding.readText(Charsets.US_ASCII)
                if(!hashPattern.matches(digest)) continue
                val media = File(store,"$digest.mp4")
                if(!media.isFile || media.canonicalFile!=media.absoluteFile || media.length() !in 1..40L*1024*1024) continue
                if(bindings.any { it != binding && it.readText(Charsets.US_ASCII)==digest }) continue
                val references=listOf(row.key,hash,digest)
                if(rows.any { it.key!=row.key && strings(JSONObject(it.payload)).any { value -> references.any(value::contains) } }) continue
                if(BoundTikTokMedia.sha256(media)!=digest) continue
                val bytes=media.length()
                if(BoundTikTokMedia.reclaim(store,media,listOf(hash),digest)) freed+=bytes
            }
            val cache = File(root, "amara-creative-library")
            if(freed < neededBytes && cache.isDirectory) freed += ReusableCreativeCache.reclaim(cache, neededBytes - freed)
            freed
        }
    }

    /** New original-Short preparation never dispatched if its guarded ledger key is absent.
     * Release only its unique binding; shared or externally referenced media stays protected. */
    fun releaseUnusedOriginal(key:String,file:File):Boolean = synchronized(BoundTikTokMedia) {
        if(!key.startsWith("youtube-original:") || file.parentFile?.canonicalFile!=File(root,"youtube-bound-video").canonicalFile ||
            !file.isFile || file.canonicalFile!=file.absoluteFile || !hashPattern.matches(file.nameWithoutExtension)) return@synchronized false
        withReferences { transactions,rows ->
            if(transactions.any { it.idempotencyKey==key }) return@withReferences false
            val own=rows.singleOrNull { it.key==key && it.kind=="YOUTUBE_SHORT_PUBLISH" } ?: return@withReferences false
            val payload=JSONObject(own.payload)
            if(!payload.optBoolean("catalogue_cycle") || payload.optString("source_post_key")!=key) return@withReferences false
            val digest=file.nameWithoutExtension
            val bindings=file.parentFile!!.listFiles()?.filter { it.extension=="binding" && it.readText()==digest } ?: return@withReferences false
            val expected=BoundTikTokMedia.sha256(key.toByteArray())
            if(bindings.size!=1 || bindings.single().nameWithoutExtension!=expected || BoundTikTokMedia.sha256(file)!=digest) return@withReferences false
            if(rows.any { it.key!=key && strings(JSONObject(it.payload)).any { value -> value.contains(digest) || value.contains(key) || value.contains(expected) } }) return@withReferences false
            BoundTikTokMedia.reclaim(file.parentFile!!,file,listOf(expected),digest)
        }
    }

    /** Retain a full day of review media; reclaim only proven terminal bindings, including shared failed/verified media. */
    fun reclaimOldVerified(now: Long = System.currentTimeMillis()): Map<String, Any> = synchronized(BoundTikTokMedia) {
        withReferences { transactions, rows ->
            val byHash = transactions.associateBy { BoundTikTokMedia.sha256(it.idempotencyKey.toByteArray()) }
            val cutoff = now - 86_400_000L
            var bytes = 0L
            var count = 0
            for (candidate in snapshot(transactions, rows, archivedVerifiedCutoff = cutoff).candidates) {
                if (candidate.file.lastModified() > cutoff || candidate.bindings.any { hash ->
                    val effect = byHash[hash]
                    effect == null || effect.state !in safeStates || effect.updatedAt > cutoff
                }) continue
                if (BoundTikTokMedia.reclaim(candidate.file.parentFile!!, candidate.file, candidate.bindings, candidate.digest)) {
                    bytes += candidate.bytes
                    count++
                }
            }
            for(name in listOf("tiktok-bound-video","youtube-bound-video")) bytes += reclaimClosedPreparations(File(root,name))
            val cache = File(root, "amara-creative-library")
            if(cache.isDirectory) bytes += ReusableCreativeCache.reclaim(cache, Long.MAX_VALUE, cutoff)
            mapOf("reclaimedBytes" to bytes, "removedCount" to count,
                "automaticCleanup" to true, "deviceFreeBytes" to root.usableSpace,
                "mediaAllowanceBytes" to AdaptiveMediaStorage.read(File(root,"tiktok-bound-media")).totalAllowance)
        }
    }

    private fun <T> withReferences(block: (List<SideEffectTransaction>, List<WorkQueue.MediaCleanupReference>) -> T): T =
        synchronized(memory) {
            val db = memory.writableDatabase
            db.beginTransaction()
            try {
                val transactions = memory.allSideEffectTransactions()
                // Media reclamation proof is validated per candidate in snapshot(); the ledger
                // legitimately stores heterogeneous rows (e.g. TargetRule.NONE with blank
                // target), so a single unusual row must not abort the whole preview.
                queue.withMediaCleanupReferences { rows ->
                    check(rows.all { it.status in queueStates }) { "Unknown media queue state" }
                    block(transactions, rows)
                }.also { db.setTransactionSuccessful() }
            } finally {
                db.endTransaction()
            }
        }

    private fun snapshot(transactions: List<SideEffectTransaction>, rows: List<WorkQueue.MediaCleanupReference>, archivedVerifiedCutoff: Long? = null): Snapshot {
        val transactionsByHash = transactions.groupBy { BoundTikTokMedia.sha256(it.idempotencyKey.toByteArray()) }
        val rowsByKey = rows.associateBy { it.key }
        val payloads = rows.associateWith { strings(JSONObject(it.payload)) }
        val candidates = mutableListOf<Candidate>()
        val stores = storeNames.map { name ->
            val directory = File(root.canonicalFile, name)
            val files = if (!directory.exists()) emptyList() else {
                check(directory.isDirectory && directory.canonicalFile == directory.absoluteFile) { "Invalid media store" }
                checkNotNull(directory.listFiles()) { "Cannot read media store" }.toList()
            }
            val usedBytes = files.sumOf { it.length() }
            val storeCandidates = runCatching {
                check(files.all { it.isFile && it.canonicalFile == it.absoluteFile })
                check(files.all { Regex("[a-f0-9]{64}\\.(binding|reclaimed|jpg|mp4)").matches(it.name) })
                val bindings = files.filter { it.extension == "binding" }.associate { file ->
                    check(file.length() == 64L)
                    val digest = file.readText(Charsets.US_ASCII)
                    check(hashPattern.matches(digest))
                    file.nameWithoutExtension to digest
                }
                files.filter { it.extension == "reclaimed" }.forEach { file ->
                    check(file.length() == 64L && file.readText(Charsets.US_ASCII) == bindings[file.nameWithoutExtension])
                }
                files.filter { it.extension in setOf("jpg", "mp4") }.mapNotNull { file ->
                    val digest = file.nameWithoutExtension
                    val hashes = bindings.filterValues { it == digest }.keys.sorted()
                    val bytes = file.length()
                    if (hashes.isEmpty() || bytes !in 1..40L * 1024 * 1024) return@mapNotNull null
                    val relatedTransactions = hashes.flatMap { transactionsByHash[it].orEmpty() }
                    if (hashes.any { transactionsByHash[it]?.size != 1 }) return@mapNotNull null
                    // Every binding must map to a proven-safe TikTok transaction. A
                    // VERIFIED or UNCERTAIN transaction keeps the caption+digest proof
                    // requirement; FAILED/CANCELLED/EXPIRED attempts never dispatched,
                    // so binding identity plus terminal owner closure suffices.
                    if (relatedTransactions.any { transaction ->
                        val expectedKind = when (transaction.capability) {
                            CapabilityIds.POST_TIKTOK -> "TIKTOK_POST_PUBLISH"
                            CapabilityIds.POST_TIKTOK_STORY -> "TIKTOK_STORY_PUBLISH"
                            CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, CapabilityIds.BROADCAST_GROUP_WHATSAPP -> "WA_BROADCAST"
                            CapabilityIds.POST_YOUTUBE_SHORT -> if(name == "youtube-bound-video") "YOUTUBE_SHORT_PUBLISH" else return@mapNotNull null
                            else -> return@mapNotNull null
                        }
                        val row = rowsByKey[transaction.idempotencyKey]
                        if(expectedKind == "WA_BROADCAST") {
                            if(transaction.state !in safeStates) return@mapNotNull null
                            val payload=row?.let { JSONObject(it.payload) }
                            val status=transaction.capability==CapabilityIds.POST_WHATSAPP_MEDIA_STATUS
                            val targetOk=if(status) transaction.target=="status" else transaction.target.isNotBlank()
                            val archived=row==null && archivedVerifiedCutoff!=null && transaction.state==SideEffectState.VERIFIED && transaction.updatedAt<=archivedVerifiedCutoff && transaction.contentHash.matches(hashPattern) && targetOk
                            val mediaType=if(status && payload?.optJSONObject("ad")?.optString("format")!="photo") "video" else "photo"
                            if(!archived && (row==null || row.status !in terminalQueueStates || row.kind!=expectedKind || !targetOk || payload==null || payload.optString("message").isBlank() || (if(status) !payload.optBoolean("status_media") else payload.optString("group_target")!=transaction.target) ||
                                (transaction.state !in failureStates && transaction.contentHash!=co.sanaa.agent.core.ContentHashing.hash("${payload.optString("message")}\n$mediaType-sha256:$digest")))) return@mapNotNull null
                            return@any false
                        }
                        if(expectedKind == "YOUTUBE_SHORT_PUBLISH") {
                            if(transaction.state !in safeStates) return@mapNotNull null
                            val payload=row?.let { JSONObject(it.payload) }
                            val archived=row==null && archivedVerifiedCutoff!=null && transaction.state==SideEffectState.VERIFIED && transaction.updatedAt<=archivedVerifiedCutoff && transaction.contentHash.matches(hashPattern) && co.sanaa.agent.core.shorts.ShortsMediaPolicy.validHandle(transaction.target)
                            if(!archived && (row==null || row.status !in terminalQueueStates || row.kind!=expectedKind || payload?.optString("bound_media_sha256")!=digest || payload.optString("youtube_channel")!=transaction.target ||
                                (transaction.state !in failureStates && transaction.contentHash!=co.sanaa.agent.core.ContentHashing.hash("${payload.optJSONObject("ad")?.optString("headline").orEmpty().take(100)}\n${payload.optString("caption")}\n${payload.optString("upload_media_sha256")}")))) return@mapNotNull null
                            return@any false
                        }
                        if (transaction.state !in safeStates) return@mapNotNull null
                        if (transaction.state !in failureStates) {
                            val caption = row?.let { JSONObject(it.payload).opt("caption") as? String }
                            // Queue history can be pruned before the permanent receipt.
                            // An old VERIFIED receipt plus the exact immutable media binding
                            // remains sufficient for retention cleanup; active references
                            // below still veto reclamation. Unknown receipts never qualify.
                            val archived = row == null && archivedVerifiedCutoff != null &&
                                transaction.state == SideEffectState.VERIFIED && transaction.updatedAt <= archivedVerifiedCutoff &&
                                transaction.contentHash.matches(hashPattern) && transaction.target ==
                                (if(expectedKind == "TIKTOK_POST_PUBLISH") "tiktok" else "tiktok-story")
                            if (!archived && (row == null || row.status !in terminalQueueStates ||
                                row.kind != expectedKind || caption.isNullOrBlank() ||
                                transaction.contentHash != co.sanaa.agent.core.ContentHashing.hash("$caption\nmedia-sha256:$digest") ||
                                transaction.target != (if (expectedKind == "TIKTOK_POST_PUBLISH") "tiktok" else "tiktok-story"))) return@mapNotNull null
                        } else if (row != null && (row.status !in terminalQueueStates ||
                                row.kind != expectedKind ||
                                transaction.target != (if (expectedKind == "TIKTOK_POST_PUBLISH") "tiktok" else "tiktok-story"))) return@mapNotNull null
                        false
                    }) return@mapNotNull null
                    val keys = relatedTransactions.map { it.idempotencyKey }
                    val references = keys + hashes + digest
                    val relatedRows = rows.filter { row ->
                        row.key in keys || payloads.getValue(row).any { value -> references.any { value.contains(it) } }
                    }
                    if (relatedRows.any { it.status !in terminalQueueStates }) return@mapNotNull null
                    val referencedTransactions = relatedRows.map { row ->
                        transactions.singleOrNull { it.idempotencyKey == row.key } ?: return@mapNotNull null
                    }
                    if (referencedTransactions.any { it.state !in safeStates }) return@mapNotNull null
                    if (BoundTikTokMedia.sha256(file) != digest) return@mapNotNull null
                    val fingerprint = BoundTikTokMedia.sha256(listOf(name, file.name, bytes, file.lastModified(), hashes,
                        relatedTransactions, relatedRows, referencedTransactions).joinToString("\n").toByteArray())
                    Candidate(name, file, digest, bytes, hashes, fingerprint)
                }
            }.getOrDefault(emptyList())
            candidates.addAll(storeCandidates)
            mapOf("name" to name, "usedBytes" to usedBytes, "limitBytes" to AdaptiveMediaStorage.limit(directory),
                "deviceFreeBytes" to root.usableSpace, "deviceReserveBytes" to AdaptiveMediaStorage.read(directory).reserve,
                "automaticCleanup" to true,
                "reclaimableBytes" to storeCandidates.sumOf { it.bytes })
        }
        return Snapshot(stores, candidates)
    }

    private fun strings(value: Any?): List<String> = when (value) {
        is JSONObject -> value.keys().asSequence().flatMap { strings(value.get(it)).asSequence() }.toList()
        is JSONArray -> (0 until value.length()).flatMap { strings(value.get(it)) }
        is String -> listOf(value)
        else -> emptyList()
    }
}
