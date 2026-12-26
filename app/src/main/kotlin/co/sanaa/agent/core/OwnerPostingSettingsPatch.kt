package co.sanaa.agent.core

import org.json.JSONObject

/** A shell-owner settings patch; no identity, recipient, consent, clock or receipt writes. */
internal object OwnerPostingSettingsPatch {
    private val booleans = setOf("tikTokEnabled", "tikTokStoriesEnabled", "tikTokAlwaysOn", "tikTokSocialEnabled",
        "tikTokCommentsEnabled", "tikTokNotificationRepliesEnabled", "whatsAppEnabled", "whatsAppGroupsEnabled",
        "whatsAppStatusEnabled", "whatsAppInboundEnabled", "whatsAppFollowUpsEnabled", "whatsAppAlwaysOn",
        "instagramEnabled", "sokoAutoSync", "youtubeEnabled", "youtubeMadeForKids", "jijiScrapingEnabled")
    fun values(json: JSONObject): Map<String,Any> {
        require(json.length() in 1..booleans.size+3)
        return json.keys().asSequence().associateWith { key ->
            val value=json.get(key)
            when {
                key in booleans -> { require(value is Boolean); value }
                key=="whatsAppReplyDelaySeconds" -> { require(value is Int && value in setOf(0,30,60)); value }
                key=="whatsAppFollowUpDays" -> { require(value is Int && value in 1..4); value }
                key=="tikTokDailyCap" -> { require(value is Int && value in 1..144); value }
                else -> error("Setting is outside the owner posting patch")
            }
        }
    }
}
