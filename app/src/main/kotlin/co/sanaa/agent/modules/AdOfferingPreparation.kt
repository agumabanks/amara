package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Tries only reversible copy preparation; a pinned offering is never substituted. */
object AdOfferingPreparation {
    data class Prepared(val listing: SokoListing, val headline: String)

    suspend fun choose(
        listings: List<SokoListing>,
        pinnedId: String = "",
        select: (List<SokoListing>) -> SokoListing?,
        headline: suspend (SokoListing) -> String,
        rejected: (SokoListing) -> Unit,
        mediaReady: suspend (SokoListing) -> Boolean = { true },
        mediaRejected: (SokoListing) -> Unit = {},
    ): Prepared? {
        val remaining = listings.distinctBy { it.id }.toMutableList()
        repeat(if (pinnedId.isBlank()) 3 else 1) {
            val listing = if (pinnedId.isNotBlank()) remaining.singleOrNull { it.id == pinnedId }
                else select(remaining)
            if (listing == null) return null
            if (!mediaReady(listing)) {
                mediaRejected(listing)
                remaining.removeAll { it.id == listing.id }
                return@repeat
            }
            try { return Prepared(listing, headline(listing)) }
            catch (_: AdHeadlineUnavailable) { rejected(listing) }
            remaining.removeAll { it.id == listing.id }
        }
        if (pinnedId.isNotBlank()) return null
        // A provider outage must not strand every other grounded catalogue item.
        // Keep the three model attempts bounded; this pass uses validated local
        // copy only, with the same audience/coverage selection and no new claims.
        val grounded = remaining.mapNotNull { listing ->
            try { Prepared(listing, AdHeadline.fallback(listing.title)) }
            catch (_: AdHeadlineUnavailable) { null }
        }
        if (grounded.isEmpty()) return null
        val candidates = grounded.toMutableList()
        repeat(3) {
            val selected = select(candidates.map { it.listing }) ?: return null
            val prepared = candidates.singleOrNull { it.listing.id == selected.id } ?: return null
            if (mediaReady(selected)) return prepared
            mediaRejected(selected)
            candidates.removeAll { it.listing.id == selected.id }
        }
        return null
    }
}
