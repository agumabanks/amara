package co.sanaa.agent.actions

import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray

/** Compare the message list, never the live clock, typing header or composer chrome. */
internal object WhatsAppThreadEvidence {
    data class Node(val id: String, val text: String, val description: String,
        val children: List<Node> = emptyList())

    fun read(root: AccessibilityNodeInfo?): String {
        if (root?.packageName?.toString() != "com.whatsapp") return ""
        val list = root.findAccessibilityNodeInfosByViewId("android:id/list")
            .filter { it.isVisibleToUser }.singleOrNull() ?: return ""
        fun copy(node: AccessibilityNodeInfo, depth: Int): Node? {
            if (!node.isVisibleToUser || depth > 40) return null
            return Node(node.viewIdResourceName.orEmpty(), node.text?.toString().orEmpty(),
                node.contentDescription?.toString().orEmpty(),
                (0 until node.childCount).mapNotNull { node.getChild(it)?.let { child -> copy(child, depth + 1) } })
        }
        return copy(list, 0)?.let(::encode).orEmpty()
    }

    fun encode(list: Node): String {
        if (list.id != "android:id/list") return ""
        var messages = 0
        fun value(node: Node, ancestorIds: List<String?>): JSONArray? {
            // Only WhatsApp's delivery indicator is volatile. Never remove message
            // text just because it happens to say 'Read', 'typing' or a time.
            if (node.id == "com.whatsapp:id/status") return null
            if (node.text.isNotBlank() && (node.id == "com.whatsapp:id/message_text" ||
                    node.id == "com.whatsapp:id/bottom_message" && WhatsAppOriginRows.templateBody(ancestorIds) ||
                    node.id == "com.whatsapp:id/caption" && WhatsAppOriginRows.captionAllowed(ancestorIds))) messages++
            return JSONArray().put(node.id).put(node.text).put(node.description)
                .put(JSONArray(node.children.mapNotNull { value(it, listOf(node.id) + ancestorIds.take(4)) }))
        }
        val result = value(list, emptyList()).toString()
        return if (messages > 0) result else ""
    }
}
