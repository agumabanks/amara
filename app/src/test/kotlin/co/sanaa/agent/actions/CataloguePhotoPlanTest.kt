package co.sanaa.agent.actions

import co.sanaa.agent.modules.AmaraAdSpec
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CancellationException

class CataloguePhotoPlanTest {
    private val primary = "https://example.org/front"
    private val bad = "https://example.org/back?signature=Ab"
    private val views = listOf(primary, "https://example.org/a", "https://example.org/b", bad)
    private fun artwork(photos: List<String> = views) = AmaraAdSpec(
        "Business card", "100/=", null, "Shop", photos, "pure-space", offeringType = "SERVICE")

    @Test fun finalGalleryNeedsEverySlotEvenWhenTheCandidateCouldUseTheFirstThree() {
        val candidate = CataloguePhotoPlan(primary, artwork(views.take(3)).copy(template="editorial"))
        val selected = CataloguePhotoPlan(primary, artwork())
        assertFalse(candidate.fixed)
        assertTrue(selected.full)
        assertTrue(selected.aligned)
        assertEquals(views, selected.required)
        val missing = TikTokPhotoSelection.missingKey(bad)
        assertEquals(bad, selected.missing { it != missing })
        assertNull(candidate.missing { it != missing })
        assertNull(selected.missing { null }) // expired hold
        val changed = CataloguePhotoPlan(primary, artwork(views.take(3) + bad.lowercase()))
        assertNotEquals(selected.fingerprint, changed.fingerprint)
        assertNull(changed.missing { it != missing })
        assertFalse(selected.fingerprint.contains("signature"))
    }

    @Test fun reorderedPrimaryDuplicateOrOversizedGalleryIsNeverAligned() {
        assertFalse(CataloguePhotoPlan(primary, artwork(views.reversed())).aligned)
        assertFalse(CataloguePhotoPlan(primary, artwork(views + primary)).aligned)
        assertFalse(CataloguePhotoPlan(primary, artwork(listOf(primary) + (1..24).map { "view-$it" })).aligned)
        val second = CataloguePhotoPlan(primary, artwork(listOf(primary, bad)))
        assertEquals(bad, second.missing { it != TikTokPhotoSelection.missingKey(bad) })
    }

    @Test fun successfulProbesAreScopedToOnePreparationAndReviewedPhotosAreRechecked() {
        var seen=0
        val checks=CataloguePhotoChecks()
        checks.probe(primary,false) { seen++ }
        checks.probe(primary,false) { fail("Unexpected second probe") }
        checks.probe(primary,true) { seen++ }
        CataloguePhotoChecks().probe(primary,false) { seen++ }
        assertEquals(3,seen)
        assertThrows(IOException::class.java) { checks.probe(bad,false) { throw IOException() } }
        assertThrows(CancellationException::class.java) { checks.probe(bad,false) { throw CancellationException() } }
        checks.probe(bad,false) { seen++ }
        assertEquals(4,seen)
    }

    @Test fun repeatedServiceAndWhatsAppMissesStayIsolatedToTheExactRequiredPhoto() {
        // Synthetic fourth-slot failures, using the audit frequencies only.
        // No assumption about which original URL actually returned 404.
        val counts=listOf(9,6,6,5,5,4,3,2,2,2,1,1,1,1,1,1)
        assertEquals(50,counts.sum())
        val holds=mutableSetOf<String>()
        var attempts=0
        (counts + List(5) { 1 }).forEachIndexed { index, count ->
            val missing="$bad-$index"
            val selected=CataloguePhotoPlan(primary,artwork(views.take(3)+missing))
            repeat(count) {
                if(selected.missing { it !in holds } == null) {
                    attempts++
                    holds.add(TikTokPhotoSelection.missingKey(missing))
                }
            }
            val repaired=CataloguePhotoPlan(primary,artwork(views.take(3)+missing.lowercase()))
            assertNull(repaired.missing { it !in holds })
        }
        assertEquals(21,attempts)
    }
}
