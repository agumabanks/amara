package co.sanaa.agent.actions

internal object WhatsAppGroupInfoAwait {
    fun isGroupDetails(value: String): Boolean = Regex("^Group[\\s\\u00a0]*[·•][\\s\\u00a0]*").containsMatchIn(value)
    fun titleValue(text: String?, description: String?): String? =
        text?.trim()?.takeIf { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }
            ?: description?.takeIf { it.endsWith(", Edit name") }?.removeSuffix(", Edit name")?.trim()
                ?.takeIf { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }

    fun uniqueFullName(values: List<String>): String? {
        val full = values.map(String::trim).filter { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }
        val first = full.firstOrNull() ?: return null
        return first.takeIf { full.all { WhatsAppTargetMatching.matches(it, first) } }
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
