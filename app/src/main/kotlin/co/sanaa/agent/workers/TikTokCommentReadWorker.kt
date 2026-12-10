package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.actions.TikTokSocialSurface
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File

/** Owner-requested inspection of one uncertain comment. Never stages or sends text. */
class TikTokCommentReadWorker(context: Context, parameters: WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result {
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        runtime.workLoop.pauseForInspection(180_000)
        var found=false; var verified=false
        try {
            withTimeoutOrNull(150_000) {
                runtime.queue.withExclusiveDeviceAction {
                    if(runtime.workQueue.activeClaimCount()!=0 || !co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) return@withExclusiveDeviceAction
                    val row=runtime.tikTokSocialStore.readableDatabase.rawQuery(
                        "SELECT post_key,creator,payload,response FROM observations WHERE state='UNCERTAIN' ORDER BY reserved_at DESC LIMIT 1",null).use {
                        if(it.moveToFirst()) listOf(it.getString(0),it.getString(1),it.getString(2),it.getString(3)) else null
                    } ?: return@withExclusiveDeviceAction
                    val data=JSONObject(row[2])
                    val surface=TikTokSocialSurface(runtime.actions)
                    val profile=surface.profile() ?: return@withExclusiveDeviceAction
                    val selected=runtime.dailyPosting.tikTokHandle()
                    if(!profile.optString("handle").equals(selected,true)) return@withExclusiveDeviceAction
                    val query=data.optString("caption").replace(Regex("[\\r\\n]+")," ").take(70).trim().ifBlank { row[1] }
                    if(!surface.discover(query)) return@withExclusiveDeviceAction
                    for(i in 0 until 3) {
                        val post=surface.readPost()
                        if(post?.key==row[0] && post.caption==data.optString("caption")) {
                            found=true
                            verified=surface.verify(post,row[3],profile.optString("display_name"),profile.optString("handle")).verified
                            break
                        }
                        if(!surface.next())break
                    }
                    runtime.actions.captureScreenshot("owner_comment_read").path?.let { path ->
                        applicationContext.getExternalFilesDir("evaluation")?.let { dir ->
                            dir.mkdirs();File(path).copyTo(File(dir,"owner-comment-read.png"),overwrite=true)
                        }
                    }
                }
            }
            runtime.evaluation.record("owner_comment_read_result",fields=JSONObject().put("post_found",found)
                .put("comment_verified",verified).put("publication_attempted",false))
            runtime.evaluation.exportObservation()
            return Result.success()
        } finally { runtime.workLoop.pauseForInspection(0) }
    }
}
