package co.sanaa.agent.core.knowledge

import android.content.ContentValues
import android.content.Context
import co.sanaa.agent.BuildConfig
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
        val outcome = when {
            original == null || original.idempotencyKey != workKey -> "UNKNOWN"
            original.state == SideEffectState.VERIFIED && original.evidence.isNotBlank() -> "VERIFIED"
            original.state == SideEffectState.VERIFIED -> "UNCERTAIN"
            original.state == SideEffectState.FAILED -> "FAILED"
            original.state == SideEffectState.UNCERTAIN || original.state.noAutoRetry -> "UNCERTAIN"
            else -> "BLOCKED"
        }
        val identity = context.getSharedPreferences("learning_observation_identity", Context.MODE_PRIVATE)
        val salt = identity.getString("salt", null) ?: UUID.randomUUID().toString().also {
            check(identity.edit().putString("salt", it).commit())
        }
        fun hash(value: String) = ContentHashing.hash("$salt:$value")
        val matching = original?.takeIf { it.idempotencyKey == workKey }
        val id = hash("$scope:$workKey:$outcome:${matching?.updatedAt ?: 0}")
        val database = db.writableDatabase
        if (database.rawQuery("SELECT 1 FROM scoped_learning_observations WHERE id=?", arrayOf(id)).use { it.moveToFirst() })
            return Result.DUPLICATE
        val count = database.rawQuery("SELECT COUNT(*) FROM scoped_learning_observations", null).use { it.moveToFirst(); it.getInt(0) }
        if (count >= 50_000) return Result.CAPACITY_BLOCKED
        val values = ContentValues().apply {
            put("id", id); put("scope_id", hash(scope)); put("work_id", hash("$scope:$workKey"))
            put("kind", kind); put("outcome", outcome)
            put("source", if (matching == null) "NO_MATCHING_RECEIPT" else "CANONICAL_RECEIPT")
            put("receipt_id", matching?.let { hash(it.idempotencyKey) }.orEmpty())
            put("proof_hash", matching?.evidence?.takeIf { it.isNotBlank() }?.let(::hash).orEmpty())
            put("at", now); put("build", BuildConfig.VERSION_CODE)
        }
        check(database.insertOrThrow("scoped_learning_observations", null, values) != -1L)
        Result.RECORDED
    }
    companion object { private val lock = Any() }
}
