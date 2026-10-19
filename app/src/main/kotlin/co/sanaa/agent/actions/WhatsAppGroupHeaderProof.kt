package co.sanaa.agent.actions

/** Temporary proof from this conversation's group-info page, never a prefix identity. */
internal data class WhatsAppGroupHeaderProof private constructor(
    private val target: String, private val windowId: Int,
    private val header: String, private val status: String, private val expiresAt: Long,
) {
    fun matches(wanted: String, packageName: String, window: Int, title: String, subtitle: String, now: Long): Boolean =
        packageName == "com.whatsapp" && window == windowId && now < expiresAt &&
            WhatsAppTargetMatching.matches(target, wanted) && title == header && subtitle == status

    companion object {
        fun canInspect(header: String, target: String): Boolean {
            if (!WhatsAppTargetMatching.isTruncated(header) || WhatsAppTargetMatching.isTruncated(target)) return false
            val prefix = WhatsAppTargetMatching.searchQuery(header)
            return prefix.length >= 4 && target.startsWith(prefix, ignoreCase = true)
        }

        fun bind(target: String, fullInfoName: String, groupInfo: Boolean, originalWindow: Int,
            originalHeader: String, originalStatus: String, packageName: String, returnedWindow: Int,
            returnedHeader: String, returnedStatus: String, now: Long): WhatsAppGroupHeaderProof? {
            if (!groupInfo || !WhatsAppTargetMatching.matches(fullInfoName, target) ||
                !canInspect(originalHeader, target) || originalStatus.isBlank() || packageName != "com.whatsapp" ||
                returnedWindow < 0 || originalHeader != returnedHeader || originalStatus != returnedStatus) return null
            // Android can recreate the conversation window after the observed Back.
            // Bind to the returned window only after its header and status both agree.
            return WhatsAppGroupHeaderProof(target, returnedWindow, returnedHeader, returnedStatus, now + 30_000)
        }
    }
}
