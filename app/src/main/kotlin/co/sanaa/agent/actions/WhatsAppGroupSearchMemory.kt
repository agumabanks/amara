package co.sanaa.agent.actions

import android.content.Context
import co.sanaa.agent.core.ContentHashing
import org.json.JSONObject

/** A route preference changes lookup order only. It never establishes destination identity. */
internal class WhatsAppGroupSearchMemory(context: Context, groupId: String, target: String) {
    private val prefs = context.getSharedPreferences("whatsapp_group_search", Context.MODE_PRIVATE)
    private val key = ContentHashing.hash("$groupId:$target")
    private val history = context.getSharedPreferences("whatsapp_group_settings", Context.MODE_PRIVATE)
        .getString(groupId, null)
    val pickerFirst = prefs.getBoolean(key, history?.let {
        runCatching {
            val reason = JSONObject(it).optString("lastReason")
            reason.contains("search_surface:", true) || reason.contains("search_input:", true)
        }.getOrDefault(false)
    } ?: false)
    var attemptedPicker: Boolean? = null

    fun finish(verified: Boolean) {
        val tried = attemptedPicker ?: return
        prefs.edit().putBoolean(key, if (verified) tried else !pickerFirst).apply()
    }
}
