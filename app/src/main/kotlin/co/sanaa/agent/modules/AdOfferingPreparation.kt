package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Tries only reversible copy preparation; a pinned offering is never substituted. */
object AdOfferingPreparation {
    data class Prepared(val listing: SokoListing, val headline: String)

    /** Probe only a reversible image download/decode; cancellation must stop preparation. */
    suspend fun photoReady(load: suspend () -> Unit): Boolean = try {
        load()
        true
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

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
        var headlineAttempts = 0
        var mediaChecks = 0
        // Missing media must not spend a model attempt. If these checks are
        // exhausted, keep two photo checks for candidates with validated local copy.
        val initialMediaChecks = if (pinnedId.isBlank()) 6 else 1
        val maxHeadlineAttempts = if (pinnedId.isBlank()) 3 else 1
        while (remaining.isNotEmpty() && headlineAttempts < maxHeadlineAttempts && mediaChecks < initialMediaChecks) {
            val listing = if (pinnedId.isNotBlank()) remaining.singleOrNull { it.id == pinnedId }
                else select(remaining)
            if (listing == null) return null
            if (remaining.none { it.id == listing.id }) return null
            mediaChecks++
            if (!mediaReady(listing)) {
                mediaRejected(listing)
                remaining.removeAll { it.id == listing.id }
                continue
            }
            headlineAttempts++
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
        val totalMediaChecks = initialMediaChecks + 2
        while (candidates.isNotEmpty() && mediaChecks < totalMediaChecks) {
            val selected = select(candidates.map { it.listing }) ?: return null
            val prepared = candidates.singleOrNull { it.listing.id == selected.id } ?: return null
            mediaChecks++
            if (mediaReady(selected)) return prepared
            mediaRejected(selected)
            candidates.removeAll { it.listing.id == selected.id }
        }
        return null
    }
}
