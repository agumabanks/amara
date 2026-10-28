package co.sanaa.agent.core

import org.json.JSONObject

/** Receipt/explicit-manager evidence only. No send, model or customer-answer authority. */
internal object ManagerHandoffEvidence {
    private val keys=setOf("version","scope","manager_target","work_key","content_hash","bound_at","state",
        "receipt_evidence_hash","receipt_verified_at","ack_work_key","ack_message_hash","ack_at")
    private val hash=Regex("[a-f0-9]{64}")
    fun validate(value:JSONObject) {
        check(value.keys().asSequence().toSet()==keys && value.get("version")==1)
        for(key in listOf("scope","manager_target","work_key"))check(value.get(key) is String && value.getString(key).isNotBlank())
        check(value.getString("content_hash").matches(hash) && timestamp(value,"bound_at")>0)
        val state=value.getString("state")
        check(state in setOf("BOUND","DELIVERY_UNVERIFIED","DELIVERY_VERIFIED","CONFIGURED_MANAGER_ACKNOWLEDGED"))
        val delivered=state in setOf("DELIVERY_VERIFIED","CONFIGURED_MANAGER_ACKNOWLEDGED")
        if(delivered)check(value.getString("receipt_evidence_hash").matches(hash) && timestamp(value,"receipt_verified_at")>=timestamp(value,"bound_at"))
        else check(value.isNull("receipt_evidence_hash") && value.isNull("receipt_verified_at"))
        if(state=="CONFIGURED_MANAGER_ACKNOWLEDGED")check(value.getString("ack_work_key").isNotBlank() && value.getString("ack_message_hash").matches(hash) &&
            timestamp(value,"ack_at")>=timestamp(value,"receipt_verified_at"))
        else for(key in listOf("ack_work_key","ack_message_hash","ack_at"))check(value.isNull(key))
    }
    private fun timestamp(value:JSONObject,key:String):Long {
        check(value.get(key) is Int || value.get(key) is Long);return value.getLong(key)
    }
    fun isAcknowledgementAnswer(answer:String):Boolean=Regex("(?i)^(ACK|ACKNOWLEDGED)\\b").containsMatchIn(answer.trim())
    fun matches(value:JSONObject,scope:String,target:String,key:String,content:String):Boolean {
        validate(value)
        return value.getString("scope")==scope && value.getString("manager_target")==target && value.getString("work_key")==key && value.getString("content_hash")==ContentHashing.hash(content)
    }
    fun bind(existing:JSONObject?,scope:String,target:String,key:String,content:String,now:Long):JSONObject {
        require(listOf(scope,target,key,content).all(String::isNotBlank) && now>0)
        existing?.let { check(matches(it,scope,target,key,content)) { "HANDOFF_BINDING_CHANGED" };return JSONObject(it.toString()) }
        return JSONObject().put("version",1).put("scope",scope).put("manager_target",target).put("work_key",key)
            .put("content_hash",ContentHashing.hash(content)).put("bound_at",now).put("state","BOUND").also { row ->
                for(field in listOf("receipt_evidence_hash","receipt_verified_at","ack_work_key","ack_message_hash","ack_at"))row.put(field,JSONObject.NULL)
                validate(row)
            }
    }
    fun receiptMatches(value:JSONObject,receipt:SideEffectTransaction?,now:Long):Boolean {
        validate(value)
        return receipt!=null && receipt.idempotencyKey==value.getString("work_key") && receipt.capability==CapabilityIds.NOTIFY_OWNER_WHATSAPP &&
            receipt.target==value.getString("manager_target") && receipt.contentHash==value.getString("content_hash") &&
            receipt.state==SideEffectState.VERIFIED && receipt.evidence.isNotBlank() && receipt.createdAt>=value.getLong("bound_at") &&
            receipt.updatedAt in receipt.createdAt..now && (value.isNull("receipt_evidence_hash") ||
                (value.getString("receipt_evidence_hash")==ContentHashing.hash(receipt.evidence) && value.getLong("receipt_verified_at")==receipt.updatedAt))
    }
    fun observe(value:JSONObject,receipt:SideEffectTransaction?,now:Long):JSONObject {
        validate(value);val next=JSONObject(value.toString())
        if(receiptMatches(value,receipt,now)) {
            if(value.getString("state")!="CONFIGURED_MANAGER_ACKNOWLEDGED")next.put("state","DELIVERY_VERIFIED")
            next.put("receipt_evidence_hash",ContentHashing.hash(receipt!!.evidence)).put("receipt_verified_at",receipt.updatedAt)
        } else if(value.getString("state") in setOf("BOUND","DELIVERY_UNVERIFIED"))next.put("state","DELIVERY_UNVERIFIED")
        validate(next);return next
    }
    fun acknowledgementReference(message:String):String?=Regex("(?i)^ACK[ \\t]+(ASK-[A-F0-9]{16})$")
        .matchEntire(message.trim())?.groupValues?.get(1)?.uppercase()
    fun acknowledge(value:JSONObject,scope:String,manager:String,key:String,message:String,messageAt:Long,now:Long,receipt:SideEffectTransaction?):JSONObject {
        validate(value)
        check(value.getString("scope")==scope && value.getString("manager_target")==manager && key.isNotBlank() && acknowledgementReference(message)!=null)
        check(value.getString("state") in setOf("DELIVERY_VERIFIED","CONFIGURED_MANAGER_ACKNOWLEDGED") && receiptMatches(value,receipt,now)) { "HANDOFF_DELIVERY_UNVERIFIED" }
        check(messageAt in value.getLong("receipt_verified_at")..now && now-messageAt in 0..86_400_000L) { "HANDOFF_ACK_TIME_UNVERIFIED" }
        if(value.getString("state")=="CONFIGURED_MANAGER_ACKNOWLEDGED") {
            check(value.getString("ack_work_key")==key && value.getString("ack_message_hash")==ContentHashing.hash(message) && value.getLong("ack_at")==messageAt) { "HANDOFF_ACK_ALREADY_RECORDED" }
            return JSONObject(value.toString())
        }
        return JSONObject(value.toString()).put("state","CONFIGURED_MANAGER_ACKNOWLEDGED").put("ack_work_key",key)
            .put("ack_message_hash",ContentHashing.hash(message)).put("ack_at",messageAt).also(::validate)
    }
}
