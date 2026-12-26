package co.sanaa.agent.core.knowledge

import android.content.ContentValues
import android.content.Context
import co.sanaa.agent.BuildConfig
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.SideEffectTransaction
import co.sanaa.agent.core.work.WorkKind
import java.util.UUID

/** Optional observational intake. No customer/model text is a verification label or permission. */
internal class ScopedLearningIntake(private val context: Context, private val db: LearningDatabase,
    private val elapsed:()->Long=android.os.SystemClock::elapsedRealtime) {
    enum class Result { DISABLED, INVALID, RECORDED, DUPLICATE, CAPACITY_BLOCKED }
    fun record(scope: String, workKey: String, kind: String, now: Long = System.currentTimeMillis(),
               diagnostic:LearningDiagnosticMetadata.Input?=null, receipt: () -> SideEffectTransaction?): Result {
        val started=elapsed()
        return synchronized(storageLock) {
        val consent=LearningObservationConsent(context)
        val waited=elapsed()-started
        if(waited<0)return Result.DISABLED
        val accepted=consent.snapshot(scope,Math.addExact(now,waited)) ?: return Result.DISABLED
        if (workKey.isBlank() || workKey.length > 4096 || scope.length > 160 ||
            runCatching { WorkKind.valueOf(kind) }.isFailure || now <= 0) return Result.INVALID
        val metadata=try { LearningDiagnosticMetadata.encode(diagnostic) } catch(_:Exception) { return Result.INVALID }
        val original = receipt()
        val expected = capabilities[WorkKind.valueOf(kind)]
        val source = when {
            original == null || original.idempotencyKey != workKey -> "NO_MATCHING_RECEIPT_V2"
            expected == null -> "UNSUPPORTED_RECEIPT_KIND_V2"
            original.capability != expected -> "RECEIPT_CAPABILITY_MISMATCH_V2"
            original.target.isBlank() || !original.contentHash.matches(Regex("[a-f0-9]{64}")) ||
                original.createdAt !in 1..original.updatedAt || original.updatedAt > now -> "INVALID_RECEIPT_BINDING_V2"
            else -> "CAPABILITY_MATCHED_RECEIPT_V2"
        }
        val matching = original?.takeIf { source == "CAPABILITY_MATCHED_RECEIPT_V2" }
        val outcome = when {
            matching == null -> "UNKNOWN"
            matching.state == SideEffectState.VERIFIED && matching.evidence.isNotBlank() -> "VERIFIED"
            matching.state == SideEffectState.VERIFIED -> "UNCERTAIN"
            matching.state == SideEffectState.FAILED -> "FAILED"
            matching.state == SideEffectState.UNCERTAIN || matching.state.noAutoRetry -> "UNCERTAIN"
            else -> "BLOCKED"
        }
        val database = db.writableDatabase
        val identity = context.getSharedPreferences("learning_observation_identity", Context.MODE_PRIVATE)
        val existingSalt=identity.getString("salt", null)
        if(existingSalt.isNullOrBlank())check(!database.rawQuery("SELECT 1 FROM scoped_learning_observations LIMIT 1",null).use { it.moveToFirst() }) { "LEARNING_IDENTITY_UNAVAILABLE" }
        val salt = existingSalt?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().also {
            check(identity.edit().putString("salt", it).commit())
        }
        fun hash(value: String) = ContentHashing.hash("$salt:$value")
        val id = hash("receipt-observation-v3:$scope:$workKey:$kind:$source:$outcome:${matching?.updatedAt ?: 0}:${ContentHashing.hash(metadata.toString())}")
        if (database.rawQuery("SELECT 1 FROM scoped_learning_observations WHERE id=?", arrayOf(id)).use { it.moveToFirst() })
            return Result.DUPLICATE
        val count = database.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations", null).use { it.moveToFirst(); it.getInt(0) }
        if (count >= 50_000) return Result.CAPACITY_BLOCKED
        val values = ContentValues().apply {
            put("id", id); put("scope_id", hash(scope)); put("work_id", hash("$scope:$workKey"))
            put("kind", kind); put("outcome", outcome)
            put("source", source)
            put("receipt_id", matching?.let { hash(it.idempotencyKey) }.orEmpty())
            put("proof_hash", matching?.evidence?.takeIf { it.isNotBlank() }?.let(::hash).orEmpty())
            put("at", now); put("build", BuildConfig.VERSION_CODE);put("metadata_json",metadata.toString())
        }
        synchronized(LearningObservationConsent.lock) {
            val duration=elapsed()-started
            if(duration<0 || consent.snapshot(scope,Math.addExact(now,duration))!=accepted)return Result.DISABLED
            check(database.insertOrThrow("scoped_learning_observations", null, values) != -1L)
        }
        Result.RECORDED
        }
    }
    companion object {
        // Serialize observation storage without making consent revocation wait for receipt reads.
        internal val storageLock=Any()
        internal val V2_SOURCES=setOf("NO_MATCHING_RECEIPT_V2","UNSUPPORTED_RECEIPT_KIND_V2","RECEIPT_CAPABILITY_MISMATCH_V2","INVALID_RECEIPT_BINDING_V2","CAPABILITY_MATCHED_RECEIPT_V2")
        private val capabilities = mapOf(
            WorkKind.WA_REPLY_INBOUND to CapabilityIds.REPLY_WHATSAPP,
            WorkKind.WA_FOLLOWUP to CapabilityIds.FOLLOW_UP_WHATSAPP,
            WorkKind.WA_BROADCAST to CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            WorkKind.YOUTUBE_SHORT_PUBLISH to CapabilityIds.POST_YOUTUBE_SHORT,
            WorkKind.TIKTOK_POST_PUBLISH to CapabilityIds.POST_TIKTOK,
            WorkKind.TIKTOK_STORY_PUBLISH to CapabilityIds.POST_TIKTOK_STORY,
            WorkKind.TIKTOK_COMMENT_REPLY to CapabilityIds.TIKTOK_PUBLIC_COMMENT,
            WorkKind.INSTAGRAM_PUBLISH to CapabilityIds.POST_INSTAGRAM,
        )
    }
}
