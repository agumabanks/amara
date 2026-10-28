package co.sanaa.agent.core

import android.content.Context
import org.json.JSONObject

/** Durable routing context; a manager answer cannot choose a different customer. */
class ManagerConsultations(context: Context, private val codec: SecretCodec = AndroidKeystoreCodec(),
    private val commitRecord: ((String, String) -> Boolean)? = null) {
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
        val existing = prefs.all.entries.firstOrNull { (key, _) ->
            val row = get(key)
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
        prefs.all.entries.sortedBy { it.key }.mapNotNull { (ref,_) ->
            val row=get(ref) ?: return@mapNotNull null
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
    fun get(ref:String):JSONObject? = synchronized(lock) {
        try {
            val raw=prefs.getString(ref,null) ?: return@synchronized null
            val stored=JSONObject(raw)
            if(stored.has("consultation_envelope") || stored.has("cipher") || stored.has("iv")) decode(ref,stored)
            else stored.also { validate(ref,it);save(ref,it) } // acknowledge encryption before exposing legacy context
        } catch(_:Exception) { throw IllegalStateException("CONSULTATION_RECORD_UNAVAILABLE") }
    }
    fun waitingReferences(scope:String):List<String> = synchronized(lock) {
        if(scope.isBlank()) return@synchronized emptyList()
        prefs.all.entries.mapNotNull { (ref,_) ->
            val row=get(ref)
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
    private fun validate(ref:String,row:JSONObject) {
        check(ref.matches(Regex("ASK-[A-F0-9]{16}"))) { "CONSULTATION_REFERENCE_INVALID" }
        for(field in listOf("scope","contactId","target","question"))check(row.get(field) is String && row.getString(field).isNotBlank()) { "CONSULTATION_IDENTITY_INVALID" }
        check(row.getString("state") in setOf("WAITING","CLAIMED","NEEDS_REVIEW","ANSWERED")) { "CONSULTATION_STATE_INVALID" }
    }
    private fun alias(ref:String)="amara_consultation_"+ContentHashing.hash(ref)
    private fun decode(ref:String,envelope:JSONObject):JSONObject {
        check(envelope.keys().asSequence().toSet()==setOf("consultation_envelope","cipher","iv") && envelope.get("consultation_envelope")==1)
        val chars=codec.decrypt(alias(ref),envelope.getString("cipher"),envelope.getString("iv"))
        try {
            check(String(chars).toByteArray(Charsets.UTF_8).size<=65_536)
            val payload=JSONObject(String(chars))
            check(payload.keys().asSequence().toSet()==setOf("reference","record") && payload.getString("reference")==ref)
            return payload.getJSONObject("record").also { validate(ref,it) }
        } finally { chars.fill('\u0000') }
    }
    private fun save(ref:String,row:JSONObject) {
        validate(ref,row)
        val plain=JSONObject().put("reference",ref).put("record",row).toString()
        check(plain.toByteArray(Charsets.UTF_8).size<=65_536) { "CONSULTATION_RECORD_TOO_LARGE" }
        val chars=plain.toCharArray()
        val encrypted=try { codec.encrypt(alias(ref),chars) } finally { chars.fill('\u0000') }
        val envelope=JSONObject().put("consultation_envelope",1).put("cipher",encrypted.first).put("iv",encrypted.second)
        // Verify decryptability and exact plaintext before replacing an original legacy record.
        val verified=codec.decrypt(alias(ref),encrypted.first,encrypted.second)
        try { check(String(verified)==plain) { "CONSULTATION_ENCRYPTION_UNCONFIRMED" } } finally { verified.fill('\u0000') }
        decode(ref,envelope)
        val serialized=envelope.toString()
        check(commitRecord?.invoke(ref,serialized) ?: prefs.edit().putString(ref,serialized).commit()) { "CONSULTATION_SAVE_FAILED" }
        check(prefs.getString(ref,null)==serialized) { "CONSULTATION_SAVE_UNCONFIRMED" }
    }
    companion object {
        private val lock=Any()
        fun answerVerified(outcome:SideEffectOutcome):Boolean =
            (outcome is SideEffectOutcome.Verified && outcome.evidence.verified) ||
                (outcome is SideEffectOutcome.DuplicateBlocked && outcome.existingState==SideEffectState.VERIFIED)
    }
}
