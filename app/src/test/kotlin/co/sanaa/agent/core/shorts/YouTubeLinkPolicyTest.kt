package co.sanaa.agent.core.shorts

import org.junit.Assert.*
import org.junit.Test

class YouTubeLinkPolicyTest {
    private val links = listOf("https://soko24.co/service/12", "soko24.co/product/42", "www.example.com/shop",
        "http://example.com?a=1", "ftp://example.org/file", "https://例子.中国/产品", "xn--bcher-kva.de/shop", "192.168.1.1/shop")

    @Test fun stripsEveryTextSurfaceIncludingComments() {
        for (surface in YouTubeLinkPolicy.Surface.values()) for (link in links) {
            val text = YouTubeLinkPolicy.clean("Quality aprons UGX 20000 #Aprons\n$link", surface)
            assertTrue("$surface $link", YouTubeLinkPolicy.allowed("", text, false))
            assertTrue(text.contains("Quality aprons UGX 20000 #Aprons"))
        }
    }
    @Test fun commentsAndTitlesNeverGainLinksEvenWhenEnabled() {
        for (surface in listOf(YouTubeLinkPolicy.Surface.TITLE, YouTubeLinkPolicy.Surface.COMMENT,
            YouTubeLinkPolicy.Surface.PINNED_COMMENT)) {
            val text = YouTubeLinkPolicy.clean("Great service https://soko24.co/service/1", surface, true)
            assertEquals("Great service", text)
        }
        assertFalse(YouTubeLinkPolicy.allowed("Title", "Content", true, "https://soko24.co"))
        assertFalse(YouTubeLinkPolicy.allowed("https://soko24.co", "Content", true))
    }
    @Test fun reenabledDescriptionsHaveOnlyOneExactRoot() {
        val text = YouTubeLinkPolicy.clean(links.joinToString("\n"), YouTubeLinkPolicy.Surface.DESCRIPTION, true)
        assertEquals(1, Regex("https://").findAll(text).count())
        assertTrue(text.endsWith("https://soko24.co"))
        assertTrue(YouTubeLinkPolicy.allowed("Aprons", text, true))
        assertFalse(YouTubeLinkPolicy.allowed("Aprons", text, false))
        for (url in links + listOf("https://soko24.co/", "https://soko24.co?q=x", "https://soko24.co#x",
            "https://soko24.co.evil.com", "https://soko24.co https://soko24.co")) {
            assertFalse(url, YouTubeLinkPolicy.allowed("Title", url, true))
        }
    }
    @Test fun sourceCopyAndWhatsAppNumberArePreservedAndCleaningIsIdempotent() {
        val source = "Aprons\nWhatsApp: +256706272481\nShop: https://soko24.co/product/1"
        val clean = YouTubeLinkPolicy.clean(source, YouTubeLinkPolicy.Surface.DESCRIPTION)
        assertTrue(source.contains("https://soko24.co/product/1"))
        assertTrue(clean.contains("+256706272481"))
        assertFalse(clean.contains("Shop:"))
        assertEquals(clean, YouTubeLinkPolicy.clean(clean, YouTubeLinkPolicy.Surface.DESCRIPTION))
        assertTrue(clean.contains("Search Soko 24"))
    }
    private fun creative()=co.sanaa.agent.modules.AmaraAdSpec(
        "Aprons https://soko24.co/product/1","UGX 20000", "+256700000001","Shop example.com",
        motion=co.sanaa.agent.modules.AmaraMotionPlan("kinetic","Try aprons www.example.com","Details soko24.co/service/1",
            "Ask at https://example.com","description"))
    @Test fun youtubeArtworkSanitizesEveryDisplayedFieldWithoutChangingSource() {
        val source=creative();val clean=YouTubeLinkPolicy.artwork(source)
        assertTrue(clean.youtubeLinkFree);assertFalse(source.youtubeLinkFree)
        for(value in listOf(clean.headline,clean.brand,clean.price,clean.motion!!.hook,clean.motion.detail,clean.motion.question))
            assertTrue(value,YouTubeLinkPolicy.allowed(value,"",false))
        assertTrue(source.headline.contains("https://"))
        assertEquals(source.whatsapp,clean.whatsapp)
        assertFalse(source.toJson().has("youtube_link_free"))
        assertTrue(co.sanaa.agent.modules.AmaraAdSpec.fromJson(clean.toJson()).youtubeLinkFree)
    }
    @Test fun unsupportedArtworkAndEmptyIdentityDoNotFallBackToLinkedTemplates() {
        assertThrows(IllegalArgumentException::class.java) { YouTubeLinkPolicy.artwork(creative().copy(motion=null)) }
        assertThrows(IllegalArgumentException::class.java) { YouTubeLinkPolicy.artwork(creative().copy(aspect="square")) }
        assertThrows(IllegalArgumentException::class.java) { YouTubeLinkPolicy.artwork(creative().copy(headline="https://example.com")) }
        assertThrows(IllegalArgumentException::class.java) { creative().copy(youtubeLinkFree=true,motion=null) }
    }

}
