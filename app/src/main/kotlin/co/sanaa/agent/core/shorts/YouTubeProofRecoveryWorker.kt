package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.work.*
import co.sanaa.agent.core.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Recovers verification only. No device action, editor, publication or replay is reachable. */
class YouTubeProofRecoveryWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result = YouTubeReceiptRecoveryLock.serialized { recover() }
    private suspend fun recover():Result {
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        if(!runtime.config.ownerAllowsWork() || !runtime.config.configSyncEnabled)return Result.success()
        val files=java.io.File(applicationContext.filesDir,"youtube-shared-claims").listFiles().orEmpty()
        var pending=false
        val progress=applicationContext.getSharedPreferences("youtube_proof_recovery",Context.MODE_PRIVATE)
        val reads=YouTubeProofReads(progress)
        val rows=files.mapNotNull { file -> runCatching { file.name to JSONObject(file.readText()) }.getOrNull() }
        val batch=YouTubeIsolationPolicy.recoveryBatch(rows,progress.getString("after",null))
        for((name,row) in batch) {
            if(!runtime.config.ownerAllowsWork() || !runtime.config.configSyncEnabled)break
            val file=java.io.File(applicationContext.filesDir,"youtube-shared-claims/$name")
            val tx=runtime.memory.findSideEffectTransaction(row.optString("work_key")) ?: continue
            val provenNoDispatch=tx.state in setOf(SideEffectState.FAILED,SideEffectState.CANCELLED,SideEffectState.EXPIRED)
            if(row.optString("work_hash")!=ContentHashing.hash(tx.idempotencyKey) || !row.optString("channel").equals(tx.target,true))continue
            var verified=tx.state==SideEffectState.VERIFIED || YouTubeReceiptReconciliation(applicationContext).use{it.contains(tx)}
            var stage = "retained_inventory"
            try {
                val saved = row.optJSONObject("public_before")
                val round=if(!verified && tx.state==SideEffectState.UNCERTAIN && saved!=null)
                    reads.reserve(row.optString("shop_scope"),row.optString("work_hash"),saved.optLong("at"),
                        System.currentTimeMillis()) else null
                val moreReads=round!=null && round<YouTubeProofReads.MAX
                fun deferred(e:Exception) {
                    runtime.evaluation.record("youtube_public_recovery_deferred",fields=JSONObject()
                        .put("stage",stage).put("failure_kind",e.javaClass.simpleName)
                        .put("round",round).put("publication_attempted",false))
                }
                if(saved!=null && round!=null) {
                    // Public inventory can fail independently of the original shared claim.
                    // Preserve the unknown result and still try to close the exact V2 claim.
                    try {
                        val ids=saved.getJSONArray("video_ids")
                        val before=PublicYouTubeProof.Inventory(saved.getString("handle"),saved.getString("channel_id"),
                            (0 until ids.length()).map{ids.getString(it)}.toSet(),saved.getLong("at"))
                        val reader=PublicYouTubeReader()
                        stage="public_inventory"
                        val after=reader.inventory(before.handle)
                        if(after!=null && after.channelId==before.channelId && after.handle.equals(before.handle,true)) {
                            val source=ShortsHistoricalProof.Source(tx.idempotencyKey,row.getString("shop_scope"),
                                row.getString("title"),row.getString("caption"),row.getString("media_sha256"))
                            reads.visit((after.videoIds-before.videoIds).toList(),{ id ->
                                stage="public_video"
                                if(runtime.config.ownerAllowsWork() && runtime.config.configSyncEnabled) reader.video(id) else null
                            },::deferred) { video ->
                                stage="local_reconciliation"
                                val matched=YouTubeReceiptReconciliation(applicationContext).use {
                                    it.recordPublicTransition(tx,source,before,after,video,System.currentTimeMillis())
                                }
                                if(matched) {
                                    verified=true
                                    ShortsQueue(applicationContext).use{it.update(tx.idempotencyKey,"VERIFIED","Original public upload verified independently: ${video.id}; no replay")}
                                    runtime.evaluation.record("youtube_original_reconciled",tx.idempotencyKey,JSONObject()
                                        .put("video_id",video.id).put("verification_method","new_public_id_after_retained_pre_dispatch_inventory")
                                        .put("original_transaction_retained",true).put("publication_attempted",false))
                                }
                                matched
                            }
                        }
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) { deferred(e) }
                    if(!verified && !moreReads) {
                        runtime.evaluation.record("youtube_proof_reads_exhausted",fields=JSONObject()
                            .put("round",round).put("publication_attempted",false).put("delivery_verified",false))
                        if(runtime.config.ownerAllowsWork() && runtime.config.configSyncEnabled && runtime.config.telemetryOptIn)
                            runCatching {
                                if(runtime.backend.eventOutbox.enqueueShortsReadLimit(row.optString("shop_scope")))
                                    runtime.requestEventSync()
                            }
                    }
                }
                if(!runtime.config.ownerAllowsWork() || !runtime.config.configSyncEnabled)break
                val finishedUncertainty=!verified && !provenNoDispatch && YouTubeIsolationPolicy.bindingMatches(tx,row)
                if (!verified && YouTubeIsolationPolicy.isolated(tx, row)) {
                    // Already acknowledged as uncertain. Never re-submit the same finish.
                    if (moreReads) pending = true
                    continue
                }
                if(verified || provenNoDispatch || finishedUncertainty) {
                    val outcome=if(verified)"verified" else if(provenNoDispatch)"not_dispatched" else "uncertain"
                    stage = "cards_finalize"
                    val response=runtime.backend.coordinatePublication("finish",row.getString("channel"),row.getString("shop_scope"),
                        row.getString("claim_id"),row.getString("lease_token"),row.getString("work_hash"),row.getString("media_sha256"),
                        outcome,ContentHashing.hash("${tx.idempotencyKey}:${tx.contentHash}:$outcome"),
                        row.optString("content_identity").takeIf { row.optInt("isolation_version")==2 })
                    if(response.optBoolean("allowed") && response.optString("claim_id")==row.getString("claim_id") &&
                        (row.optInt("isolation_version")!=2 || response.optInt("isolation_version")==2)) {
                        stage = "local_claim_write"
                        row.put("state",outcome.uppercase());val atomic=android.util.AtomicFile(file);val stream=atomic.startWrite()
                        try{stream.write(row.toString().toByteArray());atomic.finishWrite(stream)}catch(e:Exception){atomic.failWrite(stream);throw e}
                    } else pending=true
                    if(finishedUncertainty && moreReads)pending=true
                } else if(moreReads) pending=true
            }catch(e:CancellationException){throw e}
            catch(e:Exception){pending=true;runtime.evaluation.record("youtube_public_recovery_deferred",fields=JSONObject()
                .put("stage",stage).put("failure_kind",e.javaClass.simpleName).put("publication_attempted",false))}
        }
        batch.lastOrNull()?.let { progress.edit().putString("after",it.first).commit() }
        return if(pending && runAttemptCount<3)Result.retry() else Result.success()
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
