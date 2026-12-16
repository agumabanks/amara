package co.sanaa.agent.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class TikTokPhotoSelectionTest {
    @Test fun fixedSlotsMatchRenderOrderAndNeverShiftAfterMissingImages() {
        val urls=listOf("primary","second","third","fourth")
        assertEquals(urls.take(3),TikTokPhotoSelection.requiredSlots("primary",urls))
        assertEquals(urls,TikTokPhotoSelection.requiredSlots("primary",urls,true))
        assertEquals(listOf("primary"),TikTokPhotoSelection.requiredSlots("primary",emptyList(),true))
        assertEquals(listOf("primary","second"),TikTokPhotoSelection.requiredSlots("primary",listOf("","second","second")))
    }

    @Test fun missingSecondaryPhotoIsSkippedOnlyForTheExactUrlUntilExpiry() {
        val bad="https://example.org/a?signature=Ab"
        val key=TikTokPhotoSelection.missingKey(bad)
        assertFalse(key.contains("signature"))
        fun blocked(url:String)=TikTokPhotoSelection.knownMissing("primary",listOf("primary",url)) {
            if(it==key) false else null
        }
        assertTrue(blocked(bad))
        assertFalse(blocked(bad.lowercase()))
        assertFalse(TikTokPhotoSelection.knownMissing(bad,emptyList()) { null })
        assertFalse(TikTokPhotoSelection.knownMissing("primary",listOf("b","c",bad)) { it!=key })
    }
    @Test fun cancellationStopsGalleryFallbackImmediately() {
        var attempts = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            TikTokPhotoSelection.decode("primary", listOf("second", "third"), 2) {
                attempts++
                throw java.util.concurrent.CancellationException("Task expired")
            }
        }
        assertEquals(1, attempts)
    }
    @Test fun unsupportedPrimaryUsesSameListingsGallery() {
        val tried = mutableListOf<String>()
        val result = TikTokPhotoSelection.decode("primary.avif", listOf("primary.avif", "gallery.webp", "gallery.jpg"), 2) {
            tried += it
            if (it == "primary.avif") throw IllegalArgumentException("Unsupported image")
            it
        }
        assertEquals(listOf("gallery.webp", "gallery.jpg"), result)
        assertEquals(listOf("primary.avif", "gallery.webp", "gallery.jpg"), tried)
    }

    @Test fun notEnoughDecodableImagesReportsTheRequiredAndActualCounts() {
        val rejection = IllegalArgumentException("Unsupported")
        val failure = assertThrows(TikTokPhotoSelection.InsufficientPhotos::class.java) {
            TikTokPhotoSelection.decode("primary", listOf("bad", "second"), 3, minimum = 3) {
                if (it == "bad") throw rejection
                it
            }
        }
        assertEquals(3, failure.required)
        assertEquals(2, failure.decoded)
        assertEquals(rejection, failure.cause)
    }
}
