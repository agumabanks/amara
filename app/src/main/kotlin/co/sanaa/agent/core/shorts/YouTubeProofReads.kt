package co.sanaa.agent.core.shorts

import android.content.SharedPreferences
import co.sanaa.agent.core.ContentHashing
import kotlinx.coroutines.CancellationException

/** Called under YouTubeReceiptRecoveryLock. Only public observations spend this
 * budget. Local proof and Cards finish acknowledgements remain independent. */
internal class YouTubeProofReads(private val prefs:SharedPreferences) {
    companion object { const val MAX=4 }
    fun reserve(scope:String,workHash:String,inventoryAt:Long,now:Long):Int? {
        if(scope.isBlank() || !workHash.matches(Regex("[a-f0-9]{64}")) ||
            !PublicYouTubeProof.windowOpen(inventoryAt,now))return null
        val key="lookup:"+ContentHashing.hash("$scope|$workHash|$inventoryAt")
        val count=prefs.getInt(key,0)
        if(count !in 0 until MAX)return null
        val edit=prefs.edit()
        // Reserve before network access. Process death and repeated discovery cannot
        // reset the counter. Only expired inventories can lose their counters.
        for((name,at) in prefs.all) {
            if(name.startsWith("expires:lookup:") && at is Long && now>at) {
                edit.remove(name).remove(name.removePrefix("expires:"))
            }
        }
        return (count+1).takeIf { edit.putInt(key,it).putLong("expires:$key",inventoryAt+86_400_000L).commit() }
    }

    /** A broken first video must not hide a matching later video. Never convert a
     * fetch failure into publication evidence or swallow worker cancellation. */
    suspend fun visit(ids:List<String>,load:suspend (String)->PublicYouTubeProof.Video?,
        failed:(Exception)->Unit,accept:(PublicYouTubeProof.Video)->Boolean):Boolean {
        for(id in ids.distinct().take(5)) {
            val video=try { load(id) }
                catch(e:CancellationException) { throw e }
                catch(e:Exception) { failed(e);continue }
            if(video!=null && video.id==id && accept(video))return true
        }
        return false
    }
}
