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
internal class ScopedLearningIntake(private val context: Context, private val db: LearningDatabase) {
    enum class Result { DISABLED, INVALID, RECORDED, DUPLICATE, CAPACITY_BLOCKED }
    fun record(scope: String, workKey: String, kind: String, now: Long = System.currentTimeMillis(),
               receipt: () -> SideEffectTransaction?): Result = synchronized(lock) {
        val consent = context.getSharedPreferences("learning_observation_consent", Context.MODE_PRIVATE)
        if (!consent.getBoolean("enabled", false) || scope.isBlank() ||
            consent.getString("scope", null) != scope || consent.getString("revision", null).isNullOrBlank() ||
            consent.getLong("expires_at", 0) <= now) return Result.DISABLED
        if (workKey.isBlank() || workKey.length > 4096 || scope.length > 160 ||
            runCatching { WorkKind.valueOf(kind) }.isFailure || now <= 0) return Result.INVALID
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
        val identity = context.getSharedPreferences("learning_observation_identity", Context.MODE_PRIVATE)
        val salt = identity.getString("salt", null) ?: UUID.randomUUID().toString().also {
            check(identity.edit().putString("salt", it).commit())
        }
        fun hash(value: String) = ContentHashing.hash("$salt:$value")
        val id = hash("receipt-label-v2:$scope:$workKey:$kind:$source:$outcome:${matching?.updatedAt ?: 0}")
        val database = db.writableDatabase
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
            put("at", now); put("build", BuildConfig.VERSION_CODE)
        }
        check(database.insertOrThrow("scoped_learning_observations", null, values) != -1L)
        Result.RECORDED
    }
    companion object {
        private val lock = Any()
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
