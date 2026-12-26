package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.actions.TikTokSocialSurface
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.ContentHashing
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** DUMP-protected receiver schedules this read-only certification. Native accessibility
 * reads on the OPPO can exceed a broadcast deadline; no comment/send method is called. */
class SocialSurfaceReadWorker(context:Context,parameters:WorkerParameters):CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result {
        val query=inputData.getString("query").orEmpty()
        if(query.length>80)return Result.failure()
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        val result=withTimeoutOrNull(180_000) {
            runtime.workLoop.pauseForInspection(240_000)
            runtime.queue.withExclusiveDeviceAction {
                val surface=TikTokSocialSurface(runtime.actions)
                val profile=surface.profile()
                val home=profile!=null && surface.home()
                val discovered=home && query.isNotBlank() && surface.discover(query) {creator ->
                    !co.sanaa.agent.core.social.TikTokProfileIdentity.isOwnCreator(creator,
                        profile?.optString("display_name").orEmpty(),profile?.optString("handle").orEmpty())
                }
                var post=if(home && (query.isBlank() || discovered))surface.readPost() else null
                if(query.isNotBlank())runtime.evaluation.record("social_search_read",fields=JSONObject()
                    .put("query_hash",ContentHashing.hash(query)).put("discovered",discovered)
                    .put("post_readable",post!=null).put("publication_attempted",false))
                val initiallyReadable=post!=null
                val otherCreator=post?.let {!co.sanaa.agent.core.social.TikTokProfileIdentity.isOwnCreator(it.creator,
                    profile?.optString("display_name").orEmpty(),profile?.optString("handle").orEmpty())} ?: false
                var seek=false;var advanced=false;var attempted=false
                if(home && post==null && inputData.getBoolean("advance",false)) {
                    seek=surface.skipUnreadableFeedPost()
                    if(seek)post=surface.readPost()
                }
                val afterSeek=post!=null
                if(post!=null && inputData.getBoolean("advance",false)) {
                    attempted=true
                    val before=post.key
                    advanced=surface.next() && surface.readPost()?.key?.let {it!=before}==true
                }
                JSONObject().put("profile_readable",profile!=null).put("home_readable",home)
                    .put("post_readable",post!=null).put("advance_attempted",attempted).put("post_advanced",advanced)
                    .put("initial_post_readable",initiallyReadable).put("unreadable_seek_completed",seek)
                    .put("other_creator",otherCreator)
                    .put("readable_after_seek",afterSeek).put("completed",true).put("publication_attempted",false)
            }
        } ?: JSONObject().put("completed",false).put("reason","bounded_diagnostic_timeout").put("publication_attempted",false)
        runtime.evaluation.record("social_surface_read",fields=result)
        java.io.File(applicationContext.filesDir,"social-surface-read.json").writeText(result.toString())
        return Result.success()
    }
}
