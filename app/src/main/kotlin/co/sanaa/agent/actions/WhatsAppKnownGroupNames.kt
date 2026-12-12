package co.sanaa.agent.actions

/** Generic avatars locate saved names only; they never establish group membership. */
internal object WhatsAppKnownGroupNames {
    // On OPPO the state is in the accessibility description, even when isSelected is false.
    fun selected(description: String, selected: Boolean): Boolean {
        val fields = description.split(',').map(String::trim)
        if (fields.last().equals("unselected", true)) return false
        return selected || fields.first().equals("Groups filter", true) &&
            fields.last().equals("selected", true)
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
