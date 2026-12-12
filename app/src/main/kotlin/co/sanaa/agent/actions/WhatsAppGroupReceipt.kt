package co.sanaa.agent.actions

import co.sanaa.agent.core.ContentHashing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Later evidence must identify the original outgoing photo, including its minute.
 * A chat title or a caption fragment alone never settles an earlier dispatch. */
internal object WhatsAppGroupReceipt {
    private const val WA = "com.whatsapp"
    private const val ID = "com.whatsapp:id/"
    private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun minuteMatches(label: String, start: Long, end: Long, now: Long, zone: ZoneId): Boolean {
        if (start <= 0 || end !in start..now || end - start > 180_000 || now - start > 4 * 3_600_000L) return false
        fun local(at: Long) = Instant.ofEpochMilli(at).atZone(zone)
        if (local(start).toLocalDate() != local(now).toLocalDate()) return false
        return (start / 60_000..end / 60_000).any { clock.format(local(it * 60_000)) == label }
    }

    data class Proof(val window: Int, val path: String, val minute: String, val status: String)
    fun read(frame: TikTokSoundSelection.Frame, target: String, caption: String, start: Long, end: Long,
             now: Long, zone: ZoneId): Proof? {
        if (frame.packageName != WA || caption.isBlank()) return null
        val nodes = frame.nodes.filter(frame::usable)
        fun unique(id: String) = nodes.singleOrNull { it.id == ID + id }
        val header = unique("conversation_contact_name") ?: return null
        if (!WhatsAppTargetMatching.matches(header.text, target) ||
            nodes.any { it.id == ID + "search_view_edit_text" || it.id == ID + "recipients_scroller" }) return null
        val expected = ContentHashing.normalize(caption)
        val label = nodes.singleOrNull { it.id == ID + "caption" && !it.editable &&
            ContentHashing.normalize(it.text) == expected } ?: return null
        val row = nodes.singleOrNull { it.id == ID + "main_layout" && frame.inside(label, it) } ?: return null
        val imageRow = frame.parent(row)?.takeIf { it.id == ID + "conversation_row_image" && frame.usable(it) } ?: return null
        if (frame.parent(imageRow)?.id != "android:id/list") return null
        fun field(id: String) = nodes.singleOrNull { it.id == ID + id && frame.inside(it, row) && row.bounds.contains(it.bounds) }
        if (field("image") == null || field("caption") != label) return null
        val date = field("date") ?: return null
        val marker = field("status") ?: return null
        val wrapper = field("date_wrapper") ?: return null
        if (date.parent != wrapper.path || marker.parent != wrapper.path ||
            !minuteMatches(date.text, start, end, now, zone)) return null
        val status = marker.description.lowercase(Locale.ROOT)
        if (status !in setOf("sent", "delivered", "read", "seen")) return null
        return Proof(frame.windowId, row.path, date.text, status)
    }

    /** The observed WhatsApp group overflow menu is a separate window. */
    fun groupMenu(labels: List<String>, hasEditor: Boolean): Boolean = !hasEditor &&
        labels in listOf("Mute notifications", "Unmute notifications").map { mute ->
            listOf("Add members", "Group info", "Group media", "Search", mute, "Chat theme", "More")
        }
}
