package co.sanaa.agent.actions

/** A locator/return marker when WhatsApp hides the drawn subtitle from accessibility.
 * This never proves a group name: the full Group Info title remains mandatory. */
internal object WhatsAppGroupHeaderStructure {
    data class Box(val window: Int, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(other: Box) = left <= other.left && top <= other.top &&
            right >= other.right && bottom >= other.bottom
        val nonempty get() = right > left && bottom > top
    }
    fun marker(packageName: String, window: Int, root: Box, headers: List<Box>,
        titles: List<Box>, holders: List<Box>, composer: Boolean, holderLabels: List<String>): String? {
        if (packageName != "com.whatsapp" || window < 0 || !composer || holderLabels.any { it.isNotBlank() }) return null
        val header = headers.singleOrNull() ?: return null
        val title = titles.singleOrNull() ?: return null
        val holder = holders.singleOrNull() ?: return null
        if (listOf(root, header, title, holder).any { it.window != window || !it.nonempty } ||
            !root.contains(header) || !header.contains(title) || !header.contains(holder) ||
            holder.top < title.bottom || holder.left != title.left) return null
        return "unreadable-subtitle-holder:${holder.left-header.left}:${holder.top-header.top}:" +
            "${holder.right-header.left}:${holder.bottom-header.top}"
    }
}
