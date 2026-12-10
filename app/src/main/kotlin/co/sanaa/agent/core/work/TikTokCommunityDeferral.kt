package co.sanaa.agent.core.work

import org.json.JSONObject

/** Only an explicit pre-dispatch yield can retain a community opportunity. */
internal object TikTokCommunityDeferral {
    const val DELAY_MS = 60_000L
    fun valid(result: WorkResult): Boolean = result.item.kind == WorkKind.TIKTOK_COMMENT_REPLY &&
        result.item.payload.optString("notification_id").isBlank() &&
        result.status == WorkStatus.SKIPPED && result.failure == null &&
        result.outcomeFacts.singleOrNull()?.let { fact ->
            runCatching { JSONObject(fact) }.getOrNull()?.let {
                it.optString("interaction_outcome") == "YIELDED_TO_PRIORITY_WORK" &&
                    it.opt("publication_attempted") == false
            }
        } == true
}
