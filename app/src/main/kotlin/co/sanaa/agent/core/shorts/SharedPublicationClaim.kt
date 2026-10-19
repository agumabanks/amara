package co.sanaa.agent.core.shorts

import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.core.ContentHashing
import java.util.UUID

/** A confirmed shared lock precedes the external trigger. Lost acknowledgements never authorize it. */
class SharedPublicationClaim(private val backend:BackendSync,private val channel:String,private val scope:String,
    private val workKey:String,private val mediaSha256:String,private val context:android.content.Context?=null) {
    private val id=UUID.randomUUID().toString()
    private val token=UUID.randomUUID().toString()+UUID.randomUUID().toString()
    private val workHash=ContentHashing.hash(workKey)
    private var acquired=false
    private var journal=org.json.JSONObject().put("claim_id",id).put("lease_token",token).put("channel",channel)
        .put("shop_scope",scope).put("work_key",workKey).put("work_hash",workHash).put("media_sha256",mediaSha256)
    private fun persist(state:String) {
        journal.put("state",state).put("updated_at",System.currentTimeMillis())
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
            evidence?.let(ContentHashing::hash)).let { it.optBoolean("allowed") && it.optString("claim_id")==id }
    suspend fun acquire():Boolean {
        persist("ACQUIRE_REQUESTED")
        acquired=request("acquire");persist(if(acquired)"PREPARING" else "DENIED");return acquired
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
        if(acquired && !finished && !triggerEntered && request("finish","not_dispatched"))persist("NOT_DISPATCHED")
    }
}
