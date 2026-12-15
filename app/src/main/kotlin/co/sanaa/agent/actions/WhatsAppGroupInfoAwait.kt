package co.sanaa.agent.actions

internal object WhatsAppGroupInfoAwait {
    fun exactStatusAudience(target: String, titles: List<String>): Boolean {
        val label = titles.singleOrNull() ?: return false
        if (!label.startsWith("Group status (") || !label.endsWith(')')) return false
        // WhatsApp retains trailing spaces inside the group label. The saved
        // full title is trimmed. Never strip a second audience or a suffix.
        val name = label.removePrefix("Group status (").dropLast(1).trimEnd(' ')
        return target.isNotBlank() && !WhatsAppTargetMatching.isTruncated(target) &&
            name == target.trimEnd(' ')
    }

    fun isGroupDetails(value: String): Boolean = Regex("^Group[\\s\\u00a0]*[·•][\\s\\u00a0]*").containsMatchIn(value.trim().replace(Regex("[\u200e\u200f]"),"").trim())
    fun titleValue(text: String?, description: String?): String? =
        text?.trim()?.takeIf { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }
            ?: description?.takeIf { it.endsWith(", Edit name") }?.removeSuffix(", Edit name")?.trim()
                ?.takeIf { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }

    fun uniqueFullName(values: List<String>): String? {
        val full = values.map(String::trim).filter { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }
        val first = full.firstOrNull() ?: return null
        return first.takeIf { full.all { WhatsAppTargetMatching.matches(it, first) } }
    }
    /** A status action may mount before the group card has finished changing windows. */
    class StatusControl(private val target: String) {
        private var lastWindow: Int? = null
        private var lastBounds: String? = null
        fun observe(window: Int, name: String?, groupDetails: Boolean, controls: Int, bounds: String = ""): String {
            val previous = lastWindow
            val previousBounds = lastBounds
            lastBounds = null
            lastWindow = null
            return when {
                window < 0 || name == null -> "group_title_unavailable"
                !WhatsAppTargetMatching.matches(name, target) -> "group_title_changed"
                !groupDetails -> "group_details_unavailable"
                controls > 1 -> "status_control_ambiguous"
                controls != 1 -> "status_control_unavailable"
                else -> {
                    lastWindow = window
                    lastBounds = bounds
                    if (previous == window && previousBounds == bounds) "ready" else "status_control_settling"
                }
            }
        }
    }

    /** Negative evidence only. A complete subgroup card without a Status tile
     * cannot authorize a different audience or any action. */
    class MissingStatus(private val target:String) {
        private var lastWindow=-1
        private var consecutive=0
        fun observe(window:Int, name:String?, statusPresent:Boolean, subgroupCard:Boolean) {
            if (window!=lastWindow || window<0 || !subgroupCard || statusPresent || name!=target) consecutive=0
            lastWindow=window
            if (window>=0 && subgroupCard && !statusPresent && name==target && target.isNotBlank()) consecutive++
        }
        fun stable()=consecutive>=4
    }

    data class Info(val fullName: String?, val groupDetails: Boolean)
    suspend fun await(read: () -> Info, settle: suspend () -> Unit, attempts: Int = 40): Info {
        var last = Info(null, false)
        repeat(attempts) { index ->
            last = read()
            if (!last.fullName.isNullOrBlank() && last.groupDetails) return last
            if (index + 1 < attempts) settle()
        }
        return last
    }
}
