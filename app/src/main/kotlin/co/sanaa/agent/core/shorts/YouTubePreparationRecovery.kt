package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject

/** Learning is restricted to whether a known pre-dispatch navigation recovery
 * helped. It cannot authorize upload, clear evidence or change selectors/identity. */
internal class YouTubePreparationRecovery(context:Context,private val appVersion:String,
    private val clock:()->Long=System::currentTimeMillis) {
    private val prefs=context.getSharedPreferences("youtube_preparation_recovery",Context.MODE_PRIVATE)
    private fun key(channel:String,scope:String,stage:String)=ContentHashing.hash("$channel|$scope|$appVersion|$stage")
    fun reserve(channel:String,scope:String,stage:String):Boolean = synchronized(LOCK) {
        if(channel.isBlank() || scope.isBlank() || stage !in RECOVERABLE)return@synchronized false
        val key=key(channel,scope,stage);val row=runCatching { JSONObject(prefs.getString(key,"{}").orEmpty()) }.getOrNull()
            ?: return@synchronized false
        val now=clock()
        if(now<row.optLong("next_at"))return@synchronized false
        // Reserve before the second preparation. Process death cannot cause an
        // immediate repeated recovery, and every caller still gets only one retry.
        row.put("next_at",now+5*60_000L).put("attempts",row.optInt("attempts")+1)
        val edit=prefs.edit().putString(key,row.toString())
        prefs.all.keys.filter { it!=key }.sortedBy { other ->
            runCatching { JSONObject(prefs.getString(other,"{}").orEmpty()).optLong("updated_at") }.getOrDefault(0)
        }.take((prefs.all.size-63).coerceAtLeast(0)).forEach(edit::remove)
        row.put("updated_at",now);edit.putString(key,row.toString()).commit()
    }
    fun complete(channel:String,scope:String,stage:String,recovered:Boolean) = synchronized(LOCK) {
        val key=key(channel,scope,stage);val row=runCatching { JSONObject(prefs.getString(key,"{}").orEmpty()) }.getOrNull() ?: return@synchronized
        val failures=if(recovered)0 else (row.optInt("failures")+1).coerceAtMost(7)
        val backoff=if(recovered)5*60_000L else (5*60_000L*(1L shl failures)).coerceAtMost(6*60*60_000L)
        row.put("failures",failures).put("recovered",recovered).put("updated_at",clock()).put("next_at",clock()+backoff)
        prefs.edit().putString(key,row.toString()).commit()
    }
    companion object {
        private val LOCK=Any()
        private val RECOVERABLE=setOf("app_start_not_ready","import_app_not_ready","import_editor_not_advanced",
            "details_channel","audience:selection_page_unconfirmed","audience:return_control_not_observed",
            "audience:selected_choice_unconfirmed")
    }
}
