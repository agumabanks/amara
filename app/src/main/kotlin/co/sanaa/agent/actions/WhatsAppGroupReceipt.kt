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

    private val clock12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    fun minuteMatches(label: String, start: Long, end: Long, now: Long, zone: ZoneId): Boolean {
        if (start <= 0 || end !in start..now || end - start > 180_000 || now - start > 4 * 3_600_000L) return false
        fun local(at: Long) = Instant.ofEpochMilli(at).atZone(zone)
        if (local(start).toLocalDate() != local(now).toLocalDate()) return false
        val displayed = label.replace('\u202f',' ').replace('\u00a0',' ').trim()
        return (start / 60_000..end / 60_000).any {
            val at=local(it*60_000)
            clock.format(at)==displayed || clock12.format(at).equals(displayed,true)
        }
    }

    data class Proof(val window: Int, val path: String, val minute: String, val status: String)
    fun headerMatches(frame:TikTokSoundSelection.Frame,target:String,
            headerProof:WhatsAppGroupHeaderProof?,elapsed:Long):Boolean {
        if(frame.packageName!=WA || frame.windowId<0)return false
        val nodes=frame.nodes.filter(frame::usable)
        fun unique(id: String) = nodes.singleOrNull { it.id == ID + id }
        val header = unique("conversation_contact_name") ?: return false
        if(nodes.any { it.id==ID+"search_view_edit_text" || it.id==ID+"recipients_scroller" ||
                it.id==ID+"media_composer_layout" || it.className.endsWith("Dialog") })return false
        if(!WhatsAppTargetMatching.matches(header.text,target)) {
            val status=unique("conversation_contact_status") ?: return false
            val contact=unique("conversation_contact") ?: return false
            if(elapsed<0 || !frame.inside(header,contact) || !frame.inside(status,contact) ||
                !contact.bounds.contains(header.bounds) || !contact.bounds.contains(status.bounds) ||
                headerProof?.matches(target,frame.packageName,frame.windowId,header.text,status.text,elapsed)!=true)return false
        }
        return true
    }

    fun read(frame: TikTokSoundSelection.Frame, target: String, caption: String, start: Long, end: Long,
             now: Long, zone: ZoneId, headerProof:WhatsAppGroupHeaderProof?=null,
             elapsed:Long=-1L): Proof? {
        if (frame.packageName != WA || caption.isBlank()) return null
        val nodes = frame.nodes.filter(frame::usable)
        fun unique(id: String) = nodes.singleOrNull { it.id == ID + id }
        val header = unique("conversation_contact_name") ?: return null
        if(!headerMatches(frame,target,headerProof,elapsed))return null
        val expected = ContentHashing.normalize(caption)
        val label = nodes.singleOrNull { it.id == ID + "caption" && !it.editable &&
            ContentHashing.normalize(it.text) == expected } ?: return null
        val row = nodes.singleOrNull { it.id == ID + "main_layout" && frame.inside(label, it) } ?: return null
        val imageRow = frame.parent(row)?.takeIf { it.id == ID + "conversation_row_image" && frame.usable(it) } ?: return null
        val list=frame.parent(imageRow)?.takeIf { it.id=="android:id/list" && frame.usable(it) } ?: return null
        val lists=nodes.filter { it.id=="android:id/list" }
        val hosts=nodes.filter { it.id==WhatsAppConversationPane.HOST }
        if(!frame.inside(row,list) || WhatsAppConversationPane.select(lists.map { it.bounds },hosts.map { it.bounds },listOf(header.bounds),
                lists.filter { item -> hosts.any { frame.inside(item,it) } }.map { it.bounds })!=list.bounds)return null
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
        labels.size == 7 && labels.take(4) == listOf("Add members", "Group info", "Group media", "Search") &&
        labels[4] in setOf("Mute notifications", "Unmute notifications") &&
        labels[5] in setOf("Chat theme", "Wallpaper") && labels[6] == "More"
}
