package co.sanaa.agent.core.work

import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** A planning pass takes one selection from General's signed Terminal reader.
 * A job can keep that selection or wait. It cannot change shops in flight.
 * Dispatch still needs independent live proof and the original channel grants. */
internal object ShopPlanning {
    private val scopeFormat = Regex("[1-9][0-9]*:[1-9][0-9]*")

    fun select(read: () -> String): String? = try {
        read().takeIf(scopeFormat::matches)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    fun conflicts(payload: JSONObject, scope: String): Boolean =
        listOf("shop_scope", "posting_shop").any { field ->
            val saved = payload.optString(field)
            saved.isNotBlank() && saved != scope
        }

    fun admit(item: WorkItem, selected: String?, observed: String?): WorkItem? {
        val p = item.payload
        val publication = when (item.kind) {
            WorkKind.WA_BROADCAST -> !p.optBoolean("read_only") && !p.optBoolean("recovery_check") &&
                (p.optBoolean("status_media") || p.optString("group_target").isNotBlank())
            WorkKind.INSTAGRAM_PUBLISH -> !p.optBoolean("detect_account_only")
            WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_STORY_PUBLISH, WorkKind.YOUTUBE_SHORT_PUBLISH -> true
            else -> false
        }
        if (!publication) return item
        if (selected == null || selected != observed || !scopeFormat.matches(selected) || conflicts(p,selected)) return null
        // Bind only newly proposed WhatsApp opportunities. Other channels bind
        // the account, original source or daily slot in their own proposal.
        if (item.kind != WorkKind.WA_BROADCAST || p.optString("shop_scope").isNotBlank()) return item
        if (p.optBoolean("group_status_video") || p.has("ad") || p.has("message") || p.has("caption")) return null
        return item.copy(payload = JSONObject(p.toString()).put("shop_scope",selected))
    }
}
