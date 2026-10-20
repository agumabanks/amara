package co.sanaa.agent.core.shorts

import android.content.Context
import android.util.AtomicFile
import androidx.work.*
import co.sanaa.agent.core.*
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** One explicitly approved receipt import and original claim finish. No UI,
 * publication, draft deletion, arbitrary proof payload or ledger rewrite. */
class ReviewedNativeYouTubeReceiptWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result = YouTubeReceiptRecoveryLock.serialized { applyReviewedReceipt() }
    private suspend fun applyReviewedReceipt():Result {
        val id=inputData.getString("review_id").orEmpty()
        val approvalHash=inputData.getString("approval_reference_sha256").orEmpty()
        if(!inputData.getBoolean("owner_approved",false) || !ReviewedNativeYouTubeReceipts.known(id) ||
            !approvalHash.matches(Regex("[a-f0-9]{64}")))return Result.failure()
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        fun permitted()=runtime.config.ownerAllowsWork() && runtime.config.configSyncEnabled
        var recordedProof=false
        var serverVerified=false
        fun audit(state:String,recorded:Boolean=recordedProof,finalized:Boolean=serverVerified) {
            val result=JSONObject().put("review_id",id).put("approval_reference_sha256",approvalHash)
                .put("status",state).put("proof_recorded",recorded).put("server_claim_verified",finalized)
                .put("original_transaction_retained",true).put("publication_attempted",false)
                .put("at",System.currentTimeMillis())
            val target=AtomicFile(File(applicationContext.filesDir,"reviewed-native-youtube-result.json"));val stream=target.startWrite()
            try{stream.write(result.toString().toByteArray());target.finishWrite(stream)}catch(e:Exception){target.failWrite(stream);throw e}
            runtime.evaluation.record("reviewed_native_youtube_receipt",fields=result)
        }
        if(!permitted())return Result.retry()
        try {
            val review=ReviewedNativeYouTubeReceipts.load(applicationContext,id) ?: run {audit("REVIEW_INDEX_UNAVAILABLE");return Result.failure()}
            val candidates=File(applicationContext.filesDir,"youtube-shared-claims").listFiles().orEmpty()
                .filter {it.name.endsWith(".json") && it.length() in 2..65_536}.mapNotNull { file ->
                    runCatching { file to JSONObject(file.readText()) }.getOrNull()
                }.filter { (_,row) -> row.optString("work_hash")==JSONObject(review.proof).getString("original_work_hash") &&
                    PublicationEvidenceView.sha(row.optString("claim_id"))==JSONObject(review.proof).getString("original_claim_hash") }
            if(candidates.size!=1) { audit("ORIGINAL_JOURNAL_NOT_UNIQUE");return Result.failure() }
            val (file,row)=candidates.single()
            val tx=runtime.memory.findSideEffectTransaction(row.optString("work_key"))
            if(tx==null || !NativeReceiptReviewPolicy.matches(tx,row,review,System.currentTimeMillis())) {
                audit("ORIGINAL_BINDING_MISMATCH");return Result.failure()
            }
            if(!permitted())return Result.retry()
            val recorded=YouTubeReceiptReconciliation(applicationContext).use {it.recordReviewedNative(tx,row,id,approvalHash)}
            if(!recorded) {audit("PROOF_CONFLICT_OR_UNAVAILABLE");return Result.failure()}
            recordedProof=true
            audit("EXACT_REVIEWED_RECEIPT_RETAINED")
            if(!permitted())return Result.retry()
            val response=runtime.backend.coordinatePublication("finish",row.getString("channel"),row.getString("shop_scope"),
                row.getString("claim_id"),row.getString("lease_token"),row.getString("work_hash"),row.getString("media_sha256"),
                "verified",review.proofSha)
            if(!response.optBoolean("allowed") || response.optString("claim_id")!=row.getString("claim_id") ||
                response.optString("state")!="VERIFIED" || response.optInt("isolation_version",1)!=1) {
                audit("ORIGINAL_CLAIM_FINISH_UNACKNOWLEDGED",true)
                return if(runAttemptCount<8)Result.retry() else Result.failure()
            }
            serverVerified=true
            row.put("state","VERIFIED").put("updated_at",System.currentTimeMillis()).put("native_review_id",id)
            val target=AtomicFile(file);val stream=target.startWrite()
            try{stream.write(row.toString().toByteArray());target.finishWrite(stream)}catch(e:Exception){target.failWrite(stream);throw e}
            audit("ORIGINAL_CLAIM_VERIFIED",true,true)
            return Result.success()
        }catch(e:CancellationException){throw e}
        catch(e:Exception) {
            audit("RETRYABLE_"+e.javaClass.simpleName)
            return if(runAttemptCount<8)Result.retry() else Result.failure()
        }
    }
    companion object {
        fun enqueueApproved(context:Context,id:String,approved:Boolean,reference:String):Boolean {
            if(!ReviewedNativeYouTubeReceipts.explicitlyApproved(id,approved,reference))return false
            WorkManager.getInstance(context).enqueueUniqueWork("youtube-reviewed-native-"+id.take(12),ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReviewedNativeYouTubeReceiptWorker>()
                    .setInputData(workDataOf("review_id" to id,"owner_approved" to true,
                        "approval_reference_sha256" to PublicationEvidenceView.sha(reference)))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL,2,TimeUnit.MINUTES).build())
            return true
        }
    }
}
