package co.sanaa.agent.core.work

import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject
import org.json.JSONArray

/**
 * Local observation only. A proposal is not evidence that a slot was eligible or sent.
 * Journal keys identify attempts. Original keys join alternative gallery preparations
 * and renewed Instagram preparations without changing queue or transaction identity.
 */
internal object PublicationObservation {
    private val groupRound = Regex(":gallery:[1-3]$")
    private val instagramRound = Regex(":preparation:[0-9]+(:retry:[0-9]+)?$")
    private val period = Regex("wa-group-period:([0-9]+):[a-f0-9]{64}")
    private val tiktok = Regex("tiktok-due-([0-9]+)")

    fun fields(item: WorkItem): JSONObject? {
        val p = item.payload
        if (p.optBoolean("read_only") || p.optBoolean("recovery_check") ||
            p.optBoolean("prepare_only") || p.optBoolean("detect_account_only")) return null
        val channel = when (item.kind) {
            WorkKind.WA_BROADCAST -> when {
                p.optBoolean("group_status_video") -> "WA_GROUP_STATUS"
                p.optBoolean("status_media") -> "WA_MY_STATUS"
                p.optString("group_id").isNotBlank() -> "WA_GROUP_CHAT"
                else -> return null
            }
            WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_STORY_PUBLISH,
            WorkKind.YOUTUBE_SHORT_PUBLISH, WorkKind.INSTAGRAM_PUBLISH -> item.kind.name
            else -> return null
        }
        val original = when (channel) {
            "WA_GROUP_STATUS" -> item.dedupeKey.replace(groupRound, "")
            "INSTAGRAM_PUBLISH" -> item.dedupeKey.replace(instagramRound, "")
            else -> item.dedupeKey
        }
        val scope = p.optString("shop_scope").ifBlank { p.optString("posting_shop") }
        val destination = when (channel) {
            "WA_GROUP_STATUS", "WA_GROUP_CHAT" -> p.optString("group_id")
            "WA_MY_STATUS" -> "my_status"
            "INSTAGRAM_PUBLISH" -> p.optString("instagram_account")
            "YOUTUBE_SHORT_PUBLISH" -> p.optString("youtube_channel").ifBlank { p.optString("posting_account") }
            else -> p.optString("posting_account")
        }
        // Never inherit a feed's scheduled time on its subsequent Story or cross-post.
        val due = when (channel) {
            "WA_GROUP_CHAT" -> period.matchEntire(original)?.groupValues?.get(1)?.toLongOrNull()
            "TIKTOK_POST_PUBLISH", "YOUTUBE_SHORT_PUBLISH" ->
                p.optLong("scheduled_at").takeIf { it > 0 } ?:
                    tiktok.matchEntire(original)?.groupValues?.get(1)?.toLongOrNull()
            else -> null
        }
        return JSONObject().put("channel",channel)
            .put("opportunity_ref",reference(scope,channel,destination,original))
            .put("scope_bound",scope.isNotBlank()).put("destination_bound",destination.isNotBlank())
            .put("attempt",item.attempt).apply {
                // Older group schedules sometimes use a bucket number instead of epoch ms.
                if (due != null && due >= 1_000_000_000_000L) put("scheduled_at",due)
                item.deadline?.let { put("deadline_at",it) }
            }
    }

    private fun reference(vararg parts: String) = ContentHashing.hash(JSONArray(parts.toList()).toString())

    fun missingOriginal(scope: String, groupId: String, base: String) = JSONObject()
        .put("channel","WA_GROUP_STATUS")
        .put("opportunity_ref",reference(scope,"WA_GROUP_STATUS",groupId,base))
        .put("scope_bound",true).put("destination_bound",true)
        .put("reason","NO_ELIGIBLE_ORIGINAL")
}

/** Suppress repeated planner observations only. Never consulted by work admission. */
internal class PublicationHoldJournal(private val emit: (String, JSONObject) -> Unit) {
    private val seen = LinkedHashMap<String, Long>()
    @Synchronized fun record(key: String, fields: JSONObject, now: Long) {
        val id = fields.getString("opportunity_ref") + "/" + fields.getString("reason")
        val previous = seen[id]
        if (previous != null && now - previous in 0L until 900_000L) return
        emit(key,fields)
        seen.remove(id)
        seen[id] = now
        if (seen.size > 256) seen.remove(seen.keys.first())
    }
}
