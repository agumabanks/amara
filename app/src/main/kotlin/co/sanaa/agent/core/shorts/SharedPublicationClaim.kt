package co.sanaa.agent.core.shorts

import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.core.ContentHashing
import java.util.UUID

/** A confirmed shared lock precedes the external trigger. Lost acknowledgements never authorize it. */
class SharedPublicationClaim(private val backend:BackendSync,private val channel:String,private val scope:String,
    private val workKey:String,private val mediaSha256:String,private val context:android.content.Context?=null,
    private val isolationIdentity:String?=null) {
    private val id=UUID.randomUUID().toString()
    private val token=UUID.randomUUID().toString()+UUID.randomUUID().toString()
    private val workHash=ContentHashing.hash(workKey)
    private var acquired=false
    private var negotiatedIsolation=if(isolationIdentity==null)1 else 0
    private var quotaVersion=0
    private var quotaCap=0
    var denialReason:String=""
        private set
    private var journal=org.json.JSONObject().put("claim_id",id).put("lease_token",token).put("channel",channel)
        .put("shop_scope",scope).put("work_key",workKey).put("work_hash",workHash).put("media_sha256",mediaSha256)
    private fun persist(state:String) {
        journal.put("state",state).put("updated_at",System.currentTimeMillis()).put("isolation_version",negotiatedIsolation)
            .put("youtube_quota_version",quotaVersion).put("youtube_24h_cap",quotaCap)
        isolationIdentity?.let { journal.put("content_identity",it) }
        val c=context ?: return
        val directory=java.io.File(c.filesDir,"youtube-shared-claims").apply { mkdirs() }
        val file=android.util.AtomicFile(java.io.File(directory,"$id.json"))
        val stream=file.startWrite()
        try { stream.write(journal.toString().toByteArray());file.finishWrite(stream) }
        catch(e:Exception){file.failWrite(stream);throw e}
    }
    fun bindPublicBefore(before:PublicYouTubeProof.Inventory?,title:String,caption:String) {
        journal.put("title",title).put("caption",caption)
        if(before!=null)journal.put("public_before",org.json.JSONObject().put("handle",before.handle)
            .put("channel_id",before.channelId).put("at",before.at).put("video_ids",org.json.JSONArray(before.videoIds.toList())))
        persist(if(acquired)"PREPARING" else "NEW")
    }
    private var finished=false
    private var armAttempted=false
    private var triggerEntered=false
    private suspend fun request(operation:String,outcome:String?=null,evidence:String?=null):Boolean =
        backend.coordinatePublication(operation,channel,scope,id,token,workHash,mediaSha256,outcome,
            evidence?.let(ContentHashing::hash),isolationIdentity).let {
            if(operation=="acquire")negotiatedIsolation=it.optInt("isolation_version",1)
            if(operation in setOf("acquire","arm")) {
                quotaVersion=it.optInt("youtube_quota_version",0);quotaCap=it.optInt("youtube_24h_cap",0)
                if(it.optString("state")=="RATE_CAP") {
                    denialReason="RATE_CAP"
                    context?.let { c -> co.sanaa.agent.core.work.WorkBlockers(c).flag(
                        "youtube-shared-rate:"+ContentHashing.hash(channel),"YouTube shared daily cap",
                        "RATE_CAP: registered YouTube destination reached its shared 24-hour cap; no upload dispatched.",
                        action="Wait for the shared allowance. Do not use another phone to bypass it.",failureClass="RATE_CAP")
                        co.sanaa.agent.core.EvaluationJournal(c).record("youtube_blocked",workKey,org.json.JSONObject()
                            .put("reason_code","RATE_CAP").put("cap",quotaCap).put("dispatch_started",false)
                            .put("scope","shared_registered_destination"))
                    }
                } else if(quotaVersion!=1 || quotaCap !in 1..2) denialReason="COORDINATION_QUOTA_UNVERIFIED"
            }
            it.optBoolean("allowed") && it.optString("claim_id")==id &&
                (operation!="arm" || (quotaVersion==1 && quotaCap in 1..2))
        }
    suspend fun acquire():Boolean {
        persist("ACQUIRE_REQUESTED")
        acquired=request("acquire");persist(if(acquired)"PREPARING" else "DENIED")
        if(acquired && ((isolationIdentity!=null && negotiatedIsolation!=2) || quotaVersion!=1 || quotaCap !in 1..2)) {
            // An old coordinator may ignore new fields. Its acknowledgement does
            // not authorize isolated dispatch; release only our own preparation.
            abandonPreparation();return false
        }
        return acquired
    }
    suspend fun arm():Boolean {
        if(!acquired || armAttempted || finished)return false
        armAttempted=true
        persist("ARM_REQUESTED")
        val allowed=request("arm")
        if(allowed) { triggerEntered=true;persist("ACTING") }
        return allowed
    }
    suspend fun finish(verified:Boolean,provenNoDispatch:Boolean,evidence:String):Boolean {
        if(!acquired || finished)return false
        val outcome=when { verified->"verified";provenNoDispatch->"not_dispatched";else->"uncertain" }
        finished=request("finish",outcome,evidence)
        if(finished)persist(outcome.uppercase())
        return finished
    }
    suspend fun abandonPreparation() {
        // No external primitive was entered: even a lost arm acknowledgement is
        // provably pre-dispatch. Once entered, only the runner outcome can release it.
        if(acquired && !finished && !triggerEntered && request("finish","not_dispatched")) { finished=true;persist("NOT_DISPATCHED") }
    }
}
