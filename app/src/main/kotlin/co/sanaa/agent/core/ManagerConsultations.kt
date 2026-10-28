package co.sanaa.agent.core

import android.content.Context
import org.json.JSONObject

/** Durable routing context; a manager answer cannot choose a different customer. */
class ManagerConsultations(context: Context) {
    private val prefs = context.getSharedPreferences("manager_consultations", Context.MODE_PRIVATE)
    fun open(source: String, scope: String, contactId: String, target: String, question: String): String = synchronized(lock) {
        require(source.isNotBlank() && scope.isNotBlank() && contactId.isNotBlank() && target.isNotBlank() && question.isNotBlank())
        val ref = "ASK-" + ContentHashing.hash("$scope:$source").take(16).uppercase()
        fun matches(row:JSONObject) = row.optString("scope")==scope && row.optString("contactId")==contactId &&
            row.optString("target")==target && ContentHashing.normalize(row.optString("question"))==ContentHashing.normalize(question.take(2000))
        get(ref)?.let { row ->
            check(matches(row)) { "CONSULTATION_SOURCE_BINDING_CHANGED" }
            return@synchronized ref // original state and outcome remain immutable under re-admission
        }
        val existing = prefs.all.entries.firstOrNull { (_, value) ->
            val row = runCatching { JSONObject(value.toString()) }.getOrNull()
            row != null && row.optString("state")=="WAITING" && matches(row)
        }?.key
        if (existing != null) return@synchronized existing
        save(ref, JSONObject().put("scope",scope).put("contactId",contactId).put("target",target)
            .put("question",question.take(2000)).put("state","WAITING").put("createdAt",System.currentTimeMillis()))
        ref
    }
    fun bindContext(ref:String,evidence:String) = synchronized(lock) {
        val row=get(ref) ?: return@synchronized
        if(row.has("customerContext")) return@synchronized
        if(evidence.isNotBlank()) { row.put("customerContext",evidence);save(ref,row) }
    }
    fun updateAfterVerifiedReply(scope:String,contactId:String,question:String,evidence:String) = synchronized(lock) {
        if(evidence.isBlank()) return@synchronized
        waitingReferences(scope).forEach { ref ->
            val row=get(ref) ?: return@forEach
            if(row.optString("contactId")==contactId && ContentHashing.normalize(row.optString("question"))==ContentHashing.normalize(question.take(2000))) {
                row.put("customerContext",evidence);save(ref,row)
            }
        }
    }
    /** Pending ownership includes interrupted claims and uncertain sends, never replay eligibility. */
    fun pending(scope:String):List<String> = synchronized(lock) {
        if(scope.isBlank()) return@synchronized emptyList()
        prefs.all.entries.sortedBy { it.key }.mapNotNull { (ref,value) ->
            val row=runCatching { JSONObject(value.toString()) }.getOrNull() ?: return@mapNotNull null
            if(row.optString("scope")!=scope || row.optString("state") !in setOf("WAITING","CLAIMED","NEEDS_REVIEW")) return@mapNotNull null
            val status=when(row.optString("state")) {
                "CLAIMED" -> "Answer claimed; delivery unresolved. Inspect its receipt; no automatic retry."
                "NEEDS_REVIEW" -> "Answer needs review; delivery unverified. No automatic retry."
                else -> "Waiting for a human answer."
            }
            "$ref — ${row.optString("question").take(220)}\n$status" +
                row.optString("manualAction").takeIf(String::isNotBlank)?.let { "\n$it" }.orEmpty()
        }
    }
    fun requireManualReply(ref:String) = synchronized(lock) {
        val row=get(ref) ?: return@synchronized
        row.put("manualAction","Open the original customer chat and reply manually; Amara could not verify a direct number. This case remains pending.")
        save(ref,row)
    }
    fun reference(message:String):String? = Regex("\\bASK-[A-Fa-f0-9]{16}\\b",RegexOption.IGNORE_CASE).find(message)?.value?.uppercase()
    fun get(ref:String):JSONObject? = synchronized(lock) { prefs.getString(ref,null)?.let(::JSONObject) }
    fun waitingReferences(scope:String):List<String> = synchronized(lock) {
        prefs.all.entries.mapNotNull { (ref,value) ->
            val row=(value as? String)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ref.takeIf { scope.isNotBlank() && row?.optString("state")=="WAITING" && row.optString("scope")==scope }
        }.sorted()
    }
    fun claim(ref:String,inboundKey:String,answer:String):JSONObject? = synchronized(lock) {
        require(inboundKey.isNotBlank() && answer.isNotBlank())
        val row=get(ref) ?: return@synchronized null
        if(row.optString("state")!="WAITING") return@synchronized null
        row.put("state","CLAIMED").put("answerWorkKey",inboundKey).put("answer",answer)
        save(ref,row);row
    }
    /** Only the exact claimed send outcome can finish its customer-answer case. */
    fun finish(ref:String,inboundKey:String,outcome:SideEffectOutcome):Boolean = synchronized(lock) {
        val row=get(ref) ?: return@synchronized false
        if(row.optString("state")!="CLAIMED" || inboundKey.isBlank() || row.optString("answerWorkKey")!=inboundKey) return@synchronized false
        row.put("state",if(answerVerified(outcome))"ANSWERED" else "NEEDS_REVIEW")
        save(ref,row);true
    }
    private fun save(ref:String,row:JSONObject) { check(prefs.edit().putString(ref,row.toString()).commit()) }
    companion object {
        private val lock=Any()
        fun answerVerified(outcome:SideEffectOutcome):Boolean =
            (outcome is SideEffectOutcome.Verified && outcome.evidence.verified) ||
                (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState==SideEffectState.VERIFIED)
    }
}
