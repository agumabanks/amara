package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.core.*
import org.json.JSONObject
import java.io.File

/** One reviewed native receipt, proposed for explicit written owner acceptance.
 * Not a general caption matcher or an automatic startup reconciliation. */
internal data class NativeReceiptIndex(val id:String,val fingerprint:String,val sourceBinding:String,val proofSha:String)

internal data class NativeReceiptReview(val id:String,val fingerprint:String,val sourceBinding:String,
    val proof:String,val proofSha:String)

internal object ReviewedNativeYouTubeReceipts {
    const val REVIEW_ID = "cdea62da69a9caeda8339bb94d2b07fc2b8ec09b70f352e7333373e5f0bf294a"
    const val ORIGINAL_FINGERPRINT = "95aa26337e4916ad2561c261acd1b7cb0b6d73151e64e5d200fa44b8d4647bc1"
    const val PROOF_SHA = "12d60ea9915b4af3b5204dad1d667368cf535c4a968fc990587d3868561ed310"
    const val ASSET_SHA = "71fafb02d0d01f572fead180a1b596645e01b614350ac39b9e643c4f59805da0"
    const val METHOD = "reviewed_native_publication"
    fun known(id:String)=id==REVIEW_ID
    fun explicitlyApproved(id:String,approved:Boolean,reference:String)=known(id) && approved &&
        reference.isNotBlank() && reference.length<=200
    fun indexedProof(tx:SideEffectTransaction,proof:String):Boolean =
        tx.capability==CapabilityIds.POST_YOUTUBE_SHORT && tx.state==SideEffectState.UNCERTAIN &&
            PublicationEvidenceView.fingerprint(tx)==ORIGINAL_FINGERPRINT && PublicationEvidenceView.sha(proof)==PROOF_SHA
    fun index(context:Context,id:String):NativeReceiptIndex? = runCatching {
        if(!known(id))return null
        val raw=context.assets.open("publication-native-review-1.json").bufferedReader().use {it.readText()}
        check(PublicationEvidenceView.sha(raw)==ASSET_SHA)
        val manifest=JSONObject(raw);check(manifest.getInt("schema")==1 && manifest.getBoolean("requires_explicit_owner_approval_before_apply"))
        val entries=manifest.getJSONArray("reviews");check(entries.length()==1)
        val row=entries.getJSONObject(0)
        check(row.getString("review_id")==REVIEW_ID && row.getString("transaction_fingerprint")==ORIGINAL_FINGERPRINT && row.getString("proof_sha256")==PROOF_SHA)
        check(!row.has("proof"))
        NativeReceiptIndex(id,ORIGINAL_FINGERPRINT,row.getString("source_binding_sha256"),PROOF_SHA)
    }.getOrNull()
    /** Evidence is separately approved and imported; the APK contains only hashes. */
    fun load(context:Context,id:String):NativeReceiptReview? = runCatching {
        val index=index(context,id) ?: return null
        val file=File(context.filesDir,"reviewed-native-youtube-approved-proof.txt")
        check(file.isFile && file.length() in 2..16_384)
        val proof=file.readText(Charsets.UTF_8)
        check(PublicationEvidenceView.sha(proof)==index.proofSha)
        NativeReceiptReview(index.id,index.fingerprint,index.sourceBinding,proof,index.proofSha)
    }.getOrNull()
}

internal object NativeReceiptReviewPolicy {
    private val fields=listOf("claim_id","work_hash","work_key","channel","shop_scope","media_sha256","title","caption")
    fun sourceBinding(row:JSONObject):String=PublicationEvidenceView.sha(fields.joinToString("|") { PublicationEvidenceView.sha(row.getString(it)) })
    fun matches(tx:SideEffectTransaction,row:JSONObject,review:NativeReceiptReview,now:Long):Boolean=runCatching {
        if(tx.capability!=CapabilityIds.POST_YOUTUBE_SHORT || tx.state!=SideEffectState.UNCERTAIN ||
            PublicationEvidenceView.fingerprint(tx)!=review.fingerprint ||
            PublicationEvidenceView.sha(review.proof)!=review.proofSha || sourceBinding(row)!=review.sourceBinding)return false
        if(row.optInt("isolation_version")!=1 || row.optString("state") !in setOf("UNCERTAIN","VERIFIED") ||
            row.getString("work_key")!=tx.idempotencyKey || row.getString("work_hash")!=ContentHashing.hash(tx.idempotencyKey) ||
            !row.getString("channel").equals(tx.target,true) || row.getString("shop_scope").isBlank() ||
            !row.getString("media_sha256").matches(Regex("[a-f0-9]{64}")) ||
            tx.contentHash!=ContentHashing.hash("${row.getString("title")}\n${row.getString("caption")}\n${row.getString("media_sha256")}"))return false
        val proof=JSONObject(review.proof)
        proof.getString("method")==ReviewedNativeYouTubeReceipts.METHOD &&
            proof.getString("video_id").matches(Regex("[A-Za-z0-9_-]{11}")) &&
            proof.getString("original_transaction_fingerprint")==review.fingerprint &&
            proof.getString("original_work_hash")==ContentHashing.hash(tx.idempotencyKey) &&
            proof.getString("original_claim_hash")==PublicationEvidenceView.sha(row.getString("claim_id")) &&
            proof.getString("source_binding_sha256")==review.sourceBinding &&
            proof.getString("caption_hash")==ContentHashing.hash(row.getString("caption")) &&
            proof.getBoolean("native_public_seen") && proof.getBoolean("native_configured_channel_seen") &&
            proof.getBoolean("native_full_caption_matched") && !proof.getBoolean("exact_published_time_asserted") &&
            !proof.has("published_at") &&
            proof.getString("native_relative_age_observed").matches(Regex("[1-9][0-9]*m")) &&
            proof.getString("native_evidence_set_sha256").matches(Regex("[a-f0-9]{64}")) &&
            proof.getLong("native_age_observed_at") in tx.updatedAt..now
    }.getOrDefault(false)
}
