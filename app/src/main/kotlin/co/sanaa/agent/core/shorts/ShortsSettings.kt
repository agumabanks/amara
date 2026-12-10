package co.sanaa.agent.core.shorts

import android.content.Context

class ShortsSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("youtube_shorts", Context.MODE_PRIVATE)
    val enabled get() = prefs.getBoolean("enabled", false)
    val channel get() = prefs.getString("channel", "").orEmpty()
    val intervalMinutes get() = if(context.getSharedPreferences("business_activity_cycle",Context.MODE_PRIVATE).getBoolean("enabled",false))
        co.sanaa.agent.core.AgentRuntime.get(context).businessCycleIntervalMinutes.toInt() else prefs.getInt("interval",240)
    val dailyCap get() = prefs.getInt("cap", 2)
    val youtubeLinksEnabled get() = prefs.getBoolean("links_enabled",false)
    val zone get() = runCatching { java.time.ZoneId.of(prefs.getString("timezone", null).orEmpty()) }
        .getOrDefault(java.time.ZoneId.systemDefault())
    val audioCleared get() = prefs.getBoolean("audio_cleared", false)
    val visibility get() = prefs.getString("visibility", "Public").orEmpty()
    val madeForKids get() = prefs.getBoolean("made_for_kids", false)
    fun all(): Map<String, Any> = mapOf("youtubeEnabled" to enabled, "youtubeChannel" to channel,
        "youtubeIntervalMinutes" to intervalMinutes, "youtubeDailyCap" to dailyCap,
        "youtubeTimezone" to zone.id,
        "youtubeAudioCleared" to audioCleared,
        "youtubeVisibility" to visibility, "youtubeMadeForKids" to madeForKids,
        "youtubeStatus" to (prefs.getString("status", null) ?: "No Shorts prepared yet"),
        "youtubeLinksEnabled" to youtubeLinksEnabled,
        "youtubePolicyBlocked" to YouTubePolicyState(context).blocked(channel),
        "youtubePolicyNotice" to YouTubePolicyState(context).notice(channel),
        "youtubePolicyScreenshot" to YouTubePolicyState(context).screenshot(channel))
    fun status(value: String) { prefs.edit().putString("status", value.take(500)).apply() }
    fun set(key: String, value: Any): Boolean {
        val edit = prefs.edit()
        when (key) {
            "youtubeEnabled" -> edit.putBoolean("enabled", value as Boolean)
            "youtubeChannel" -> {
                val channel = (value as String).trim()
                if (channel.isNotEmpty() && !ShortsMediaPolicy.validHandle(channel)) return false
                edit.putString("channel", channel)
            }
            "youtubeIntervalMinutes" -> edit.putInt("interval", (value as Number).toInt().coerceIn(10, 1440))
            "youtubeDailyCap" -> edit.putInt("cap", (value as Number).toInt().coerceIn(1, 144))
            "youtubeLinksEnabled" -> edit.putBoolean("links_enabled", value as Boolean)
            "youtubePolicyRelease" -> {
                val released=value == true && YouTubePolicyState(context).release(channel)
                if(released) co.sanaa.agent.core.AgentRuntime.get(context).evaluation.record(
                    "youtube_policy_owner_release",channel,org.json.JSONObject().put("explicit_owner_release",true))
                return released
            }
            "youtubeTimezone" -> {
                val id = (value as? String)?.trim().orEmpty()
                val zone = runCatching { java.time.ZoneId.of(id) }.getOrNull() ?: return false
                edit.putString("timezone", zone.id)
            }
            "youtubeAudioCleared" -> edit.putBoolean("audio_cleared", value as Boolean)
            "youtubeVisibility" -> {
                if (value !in setOf("Public", "Unlisted", "Private")) return false
                edit.putString("visibility", value as String)
            }
            "youtubeMadeForKids" -> edit.putBoolean("made_for_kids", value as Boolean)
            else -> return false
        }
        return edit.commit()
    }
}
