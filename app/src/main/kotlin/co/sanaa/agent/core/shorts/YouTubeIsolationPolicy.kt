package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.*
import org.json.JSONObject

/** Legacy unknown evidence stays a channel hold. Only an acknowledged, exactly
 * bound V2 journal can describe a finished item quarantine instead. */
internal object YouTubeIsolationPolicy {
    fun identity(scope:String, listing:String, title:String, caption:String):String {
        require(scope.isNotBlank() && title.isNotBlank() && caption.isNotBlank())
        // Render bytes/animation seeds and work timestamps cannot evade this key.
        return ContentHashing.hash(org.json.JSONArray(listOf(scope,listing,title,caption).map(ContentHashing::normalize)).toString())
    }
    fun bindingMatches(tx:SideEffectTransaction,row:JSONObject):Boolean =
        tx.capability==CapabilityIds.POST_YOUTUBE_SHORT && tx.state==SideEffectState.UNCERTAIN &&
        row.optInt("isolation_version")==2 &&
        row.optString("work_hash")==ContentHashing.hash(tx.idempotencyKey) &&
        row.optString("work_key")==tx.idempotencyKey && row.optString("channel").trim().equals(tx.target.trim(),true) &&
        row.optString("content_identity").matches(Regex("[a-f0-9]{64}")) &&
        row.optString("media_sha256").matches(Regex("[a-f0-9]{64}")) &&
        row.optString("title").isNotBlank() && row.optString("caption").isNotBlank() &&
        tx.contentHash==ContentHashing.hash("${row.optString("title")}\n${row.optString("caption")}\n${row.optString("media_sha256")}")

    fun isolated(tx:SideEffectTransaction,row:JSONObject):Boolean =
        row.optString("state")=="UNCERTAIN" && bindingMatches(tx,row)

    fun channelHeld(
        transactions: List<SideEffectTransaction>,
        channel: String,
        rows: List<JSONObject>,
        hasExactReceipt: (SideEffectTransaction) -> Boolean = { false },
    ): Boolean = transactions.any { tx ->
        tx.capability == CapabilityIds.POST_YOUTUBE_SHORT && tx.target.trim().equals(channel.trim(), true) &&
            (tx.state != SideEffectState.UNCERTAIN || (!hasExactReceipt(tx) && rows.none { isolated(tx, it) }))
    }

    /** Select unresolved journals before limiting, then rotate so old or denied
     * records cannot starve later recovery candidates indefinitely. */
    fun recoveryBatch(rows:List<Pair<String,JSONObject>>,after:String?,limit:Int=100):List<Pair<String,JSONObject>> {
        require(limit>0)
        val pending=rows.filter { it.second.optString("state") !in setOf("VERIFIED","NOT_DISPATCHED","DENIED") }.sortedBy { it.first }
        val start=pending.indexOfFirst { it.first==after }.let { if(it<0)0 else (it+1)%pending.size.coerceAtLeast(1) }
        return (pending.drop(start)+pending.take(start)).take(limit)
    }
}
