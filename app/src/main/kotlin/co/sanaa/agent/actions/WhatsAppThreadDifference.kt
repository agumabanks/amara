package co.sanaa.agent.actions

import org.json.JSONArray

/** Aggregate-only explanation of a failed comparison; never authorizes a send. */
internal object WhatsAppThreadDifference {
    data class Summary(val readable: Boolean, val messageContentChanged: Boolean,
        val otherContentChanged: Boolean, val structureChanged: Boolean,
        val expectedNodes: Int, val observedNodes: Int)
    private data class Parts(val structure: MutableList<String> = mutableListOf(),
        val messages: MutableList<String> = mutableListOf(), val other: MutableList<String> = mutableListOf())

    private fun parse(value: String): Parts? {
        if (value.isBlank() || value.length > 100_000) return null
        return try {
            val parts = Parts()
            fun visit(node: JSONArray, depth: Int) {
                require(depth <= 40 && parts.structure.size < 5000 && node.length() == 4)
                val id = node.getString(0)
                val text = node.getString(1)
                val description = node.getString(2)
                val children = node.getJSONArray(3)
                parts.structure.add("$id:${children.length()}")
                val content = JSONArray().put(id).put(text).put(description).toString()
                if (id == "com.whatsapp:id/message_text" || id == "com.whatsapp:id/caption" || id == "com.whatsapp:id/bottom_message")
                    parts.messages.add(content)
                else if (text.isNotBlank() || description.isNotBlank()) parts.other.add(content)
                for (i in 0 until children.length()) visit(children.getJSONArray(i), depth + 1)
            }
            visit(JSONArray(value), 0)
            parts
        } catch (_: Exception) { null }
    }

    fun compare(expected: String, observed: String): Summary {
        val a = parse(expected)
        val b = parse(observed)
        if (a == null || b == null) return Summary(false, false, false, false, 0, 0)
        return Summary(true, a.messages != b.messages, a.other != b.other,
            a.structure != b.structure, a.structure.size, b.structure.size)
    }
}
