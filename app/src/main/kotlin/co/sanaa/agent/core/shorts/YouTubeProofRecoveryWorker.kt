package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.work.*
import co.sanaa.agent.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Recovers verification only. No device action, editor, publication or replay is reachable. */
class YouTubeProofRecoveryWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result {
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        if(!runtime.config.ownerAllowsWork() || !runtime.config.configSyncEnabled)return Result.success()
        val files=java.io.File(applicationContext.filesDir,"youtube-shared-claims").listFiles().orEmpty()
        var pending=false
        for(file in files.sortedBy{it.lastModified()}.takeLast(100)) {
            val row=runCatching{JSONObject(file.readText())}.getOrNull() ?: continue
            if(row.optString("state") in setOf("VERIFIED","NOT_DISPATCHED","DENIED"))continue
            val tx=runtime.memory.findSideEffectTransaction(row.optString("work_key")) ?: continue
            val provenNoDispatch=tx.state in setOf(SideEffectState.FAILED,SideEffectState.CANCELLED,SideEffectState.EXPIRED)
            if(row.optString("work_hash")!=ContentHashing.hash(tx.idempotencyKey) || !row.optString("channel").equals(tx.target,true))continue
            var verified=tx.state==SideEffectState.VERIFIED || YouTubeReceiptReconciliation(applicationContext).use{it.contains(tx)}
            try {
                if(!verified && !provenNoDispatch && tx.state==SideEffectState.UNCERTAIN) {
                    val saved=row.optJSONObject("public_before")
                    if(saved!=null) {
                        val ids=saved.getJSONArray("video_ids")
                        val before=PublicYouTubeProof.Inventory(saved.getString("handle"),saved.getString("channel_id"),
                            (0 until ids.length()).map{ids.getString(it)}.toSet(),saved.getLong("at"))
                        val reader=PublicYouTubeReader();val after=reader.inventory(before.handle)
                        if(after!=null)for(id in (after.videoIds-before.videoIds).take(5)) {
                            val video=reader.video(id) ?: continue
                            val source=ShortsHistoricalProof.Source(tx.idempotencyKey,row.getString("shop_scope"),row.getString("title"),row.getString("caption"),row.getString("media_sha256"))
                            if(YouTubeReceiptReconciliation(applicationContext).use { it.recordPublicTransition(tx,source,before,after,video,System.currentTimeMillis()) }) {
                                verified=true
                                ShortsQueue(applicationContext).use{it.update(tx.idempotencyKey,"VERIFIED","Original public upload verified independently: ${video.id}; no replay")}
                                runtime.evaluation.record("youtube_original_reconciled",tx.idempotencyKey,JSONObject()
                                    .put("video_id",video.id).put("verification_method","new_public_id_after_retained_pre_dispatch_inventory")
                                    .put("original_transaction_retained",true).put("publication_attempted",false))
                                break
                            }
                        }
                    }
                }
                if(verified || provenNoDispatch) {
                    val outcome=if(verified)"verified" else "not_dispatched"
                    val response=runtime.backend.coordinatePublication("finish",row.getString("channel"),row.getString("shop_scope"),
                        row.getString("claim_id"),row.getString("lease_token"),row.getString("work_hash"),row.getString("media_sha256"),
                        outcome,ContentHashing.hash("${tx.idempotencyKey}:${tx.contentHash}:$outcome"))
                    if(response.optBoolean("allowed")) {
                        row.put("state",outcome.uppercase());val atomic=android.util.AtomicFile(file);val stream=atomic.startWrite()
                        try{stream.write(row.toString().toByteArray());atomic.finishWrite(stream)}catch(e:Exception){atomic.failWrite(stream);throw e}
                    } else pending=true
                } else pending=true
            }catch(e:CancellationException){throw e}
            catch(e:Exception){pending=true;runtime.evaluation.record("youtube_public_recovery_deferred",fields=JSONObject()
                .put("failure_kind",e.javaClass.simpleName).put("publication_attempted",false))}
        }
        return if(pending && runAttemptCount<8)Result.retry() else Result.success()
    }
    companion object {
        fun enqueue(context:Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("youtube-public-proof-recovery",ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<YouTubeProofRecoveryWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .setInitialDelay(2,TimeUnit.MINUTES).setBackoffCriteria(BackoffPolicy.EXPONENTIAL,2,TimeUnit.MINUTES).build())
        }
    }
}
