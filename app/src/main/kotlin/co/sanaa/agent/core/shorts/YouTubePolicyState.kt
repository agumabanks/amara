package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.notifications.NotificationReporter
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Read-only policy observation. Only the owner can clear a latched block. */
internal class YouTubePolicyState(private val context: Context) {
    private val prefs=context.getSharedPreferences("youtube_policy_guard",Context.MODE_PRIVATE)
    private fun key(channel:String)="blocked:${channel.lowercase()}"
    fun blocked(channel: String): Boolean = key(channel) in volatileBlocks || prefs.getBoolean(key(channel),false)
    fun release(channel: String): Boolean = prefs.edit().putBoolean(key(channel),false).commit().also {
        if(it) volatileBlocks.remove(key(channel))
    }
    fun notice(channel:String):String = prefs.getString("notice:${channel.lowercase()}","").orEmpty()
    fun screenshot(channel:String):String = prefs.getString("screenshot:${channel.lowercase()}","").orEmpty()

    suspend fun observe(channel: String, actions: AccessibilityActions): Boolean {
        if(blocked(channel)) return true
        val snapshot=actions.snapshot()
        if(snapshot.packageName !in setOf("com.google.android.youtube","com.google.android.apps.youtube.creator")) return false
        val text=snapshot.visibleText.joinToString("\n")
        if(detected(text)==null) return false
        // Capture the unchanged screen before any editor/navigation action.
        val shot=actions.captureScreenshot("youtube_policy_notice")
        val key=key(channel)
        volatileBlocks.add(key)
        val stored=prefs.edit().putBoolean(key,true)
            .putString("notice:${channel.lowercase()}",text.take(4000))
            .putString("screenshot:${channel.lowercase()}",shot.path ?: shot.failure.orEmpty()).commit()
        ShortsQueue(context).use { it.parkAll("POLICY_STATE_DETECTED") }
        val runtime=AgentRuntime.get(context)
        runtime.evaluation.record("youtube_policy_block",channel,JSONObject()
            .put("reason_code","POLICY_STATE_DETECTED").put("exact_text",text.take(4000))
            .put("screenshot",shot.path ?: shot.failure.orEmpty()).put("persisted",stored))
        runtime.workQueue.parkPendingYouTubePolicy()
        runtime.reporter.report("YouTube policy notice: $channel",
            "YouTube actions stopped. Exact screen text:\n${text.take(4000)}\nScreenshot: ${shot.path ?: shot.failure.orEmpty()}",
            NotificationReporter.Priority.ACTION_NEEDED)
        return true
    }

    companion object {
        private val volatileBlocks=ConcurrentHashMap.newKeySet<String>()
        fun detected(text: String): String? {
            val lower=text.lowercase()
            return when {
                Regex("(?i)(community guidelines|policy violation|harmful or dangerous|removed content|content removed|your video was removed|channel.{0,40}warning|warning.{0,40}(channel|guideline|policy)|policy warning|strike|uploading is restricted|can't upload|cannot upload|policy training|appeal this decision)").containsMatchIn(text) -> "POLICY_STATE_DETECTED"
                lower.contains("take action") && lower.contains("youtube") -> "POLICY_STATE_DETECTED"
                else -> null
            }
        }
        fun ownerOnlyControl(label:String):Boolean = Regex("(?i)\\b(appeal|training|dismiss|clear notice|take action)\\b").containsMatchIn(label)
    }
}
