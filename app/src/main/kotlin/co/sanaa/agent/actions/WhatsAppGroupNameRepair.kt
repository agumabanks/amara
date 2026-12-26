package co.sanaa.agent.actions

/** A locator prefix is repaired only against one complete, explicitly observed group identity. */
object WhatsAppGroupNameRepair {
    /** Use the same equivalence as destination verification, including invisible marks. */
    internal fun collisionsOnPage(names: List<String>): Set<String> =
        names.filterTo(linkedSetOf()) { name -> names.count { WhatsAppTargetMatching.matches(it, name) } > 1 }

    internal fun repairCandidates(names: List<String>, duplicates: Set<String>, complete: Boolean): List<String> =
        if (complete && duplicates.isEmpty()) names else emptyList()

    private fun normalized(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFC)
        .replace(Regex("[\\p{Cf}]"), "").replace(Regex("[\\s\\u00a0]+"), " ").trim().lowercase(java.util.Locale.ROOT)

    fun resolve(savedName: String, savedNames: List<String>, observedFullNames: List<String>): String? {
        if (!WhatsAppTargetMatching.isTruncated(savedName)) return null
        val prefix = normalized(WhatsAppTargetMatching.searchQuery(savedName))
        if (prefix.length < 8) return null
        val candidates = observedFullNames.filter { it.isNotBlank() && !WhatsAppTargetMatching.isTruncated(it) }
            .distinctBy(::normalized).filter { normalized(it).startsWith(prefix) }
        val candidate = candidates.singleOrNull() ?: return null
        val complete = normalized(candidate)
        if (savedNames.any { !WhatsAppTargetMatching.isTruncated(it) && normalized(it) == complete }) return null
        val competing = savedNames.filter { WhatsAppTargetMatching.isTruncated(it) }
            .filter { complete.startsWith(normalized(WhatsAppTargetMatching.searchQuery(it))) }
        if (competing.size != 1 || normalized(competing.single()) != normalized(savedName)) return null
        return candidate.trim()
    }
}
