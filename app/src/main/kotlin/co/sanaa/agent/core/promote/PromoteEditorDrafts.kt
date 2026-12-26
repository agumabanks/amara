package co.sanaa.agent.core.promote

import android.content.Context
import org.json.JSONObject
import java.util.UUID

/** Device-local editing recipes. Approval artifacts are always generated again after reopening. */
class PromoteEditorDrafts(context: Context, private val scope: String) {
    init { require(scope.isNotBlank()) }
    private val preferences = context.getSharedPreferences("promote_editor_drafts", Context.MODE_PRIVATE)
    private fun key(id: String): String {
        require(UUID.fromString(id).toString() == id)
        return "$scope/$id"
    }

    fun save(id: String, recipe: String) {
        val data = JSONObject(recipe)
        require(data.getString("scope") == scope && data.getString("briefId") == id)
        require(!data.has("approvedArtwork") && !data.has("reviewedMovie") && !data.has("reviewedPortrait"))
        data.put("savedAt", System.currentTimeMillis())
        check(preferences.edit().putString(key(id), data.toString()).commit()) { "Could not save your draft." }
    }

    fun read(id: String): String? = preferences.getString(key(id), null)

    fun list(): List<Map<String, Any>> = preferences.all.entries
        .filter { it.key.startsWith("$scope/") }
        .mapNotNull { entry ->
            val recipe = runCatching { JSONObject(entry.value as String) }.getOrNull() ?: return@mapNotNull null
            mapOf("id" to entry.key.substringAfterLast('/'), "title" to recipe.optString("title").ifBlank { "Untitled ad" },
                "savedAt" to recipe.optLong("savedAt"))
        }.sortedByDescending { it["savedAt"] as Long }

    fun remove(id: String) = preferences.edit().remove(key(id)).commit()
}
