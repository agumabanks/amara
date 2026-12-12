package co.sanaa.agent.actions

/** Generic avatars locate saved names only; they never establish group membership. */
internal object WhatsAppKnownGroupNames {
    const val MANAGEMENT_PAGES = 60

    // Reserve time to return to the filter before the management screen's 80s timeout.
    fun canAdvance(pagesRead: Int, limit: Int, elapsedMs: Long): Boolean =
        pagesRead < limit.coerceIn(1, MANAGEMENT_PAGES) && elapsedMs in 0L..45_000L

    // On OPPO the state is in the accessibility description, even when isSelected is false.
    fun selected(description: String, selected: Boolean): Boolean {
        val fields = description.split(',').map(String::trim)
        if (fields.last().equals("unselected", true)) return false
        return selected || fields.first().equals("Groups filter", true) &&
            fields.last().equals("selected", true)
    }

    /** The filter strip scrolls out of view. Names collected there are hints only.
     * Drop the batch on a changed list, contradictory filter, or failed return check. */
    class FilteredPages(startedSelected: Boolean) {
        private var valid = startedSelected
        private val hints = mutableListOf<List<String>>()
        fun page(sameList: Boolean, selected: Boolean?, rows: List<Pair<String, String>>) {
            if (!sameList || selected == false) valid = false
            if (valid && selected == null) hints.add(reviewRows(true, rows))
        }
        fun confirmed(sameList: Boolean, selected: Boolean): List<List<String>>? =
            if (valid && sameList && selected) hints.toList() else null
    }

    /** Generic pictures and status avatars may stage a row for review, never grant group identity. */
    fun reviewRows(selected: Boolean, rows: List<Pair<String, String>>): List<String> {
        if (!selected) return emptyList()
        return rows.mapNotNull { (name, avatar) ->
            name.trim().takeIf { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) &&
                WhatsAppTargetMatching.searchThumbnailMatches(avatar, it) }
        }
    }

    fun visible(descriptions: List<String>, savedNames: Collection<String>): List<String> =
        savedNames.filter { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }.distinct()
            .filter { name -> descriptions.count { WhatsAppTargetMatching.searchThumbnailMatches(it, name) } == 1 }
}
