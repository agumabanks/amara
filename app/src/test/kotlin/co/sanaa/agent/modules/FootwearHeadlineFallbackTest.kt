package co.sanaa.agent.modules
import org.junit.Assert.*
import org.junit.Test
class FootwearHeadlineFallbackTest {
    @Test fun capturedRejectedFootwearRetainsActualOfferingNouns() {
        val samples=mapOf(
            "All Star Classic Unisex Low-Top Sneakers" to "Low-top Sneakers",
            "NIKE CALM MULE LT SMOKE GREY/LT SMOKE GREY" to "Nike Calm Mule",
            "PUMA Speedcat OG Leather Sneakers Youth -All Time Red-PUMA White" to "Puma Leather Sneakers",
            "Crestar Unisex Suede Comfort Clogs" to "Suede Comfort Clogs",
            "Men's New Fashion Work Formal Leather Shoes-Black Formal Shoes" to "Formal Shoes",
            "Men's large outdoor non-slip hiking shoes - Grey" to "Hiking Shoes",
            "YEEZY FOAM RNR MX CINDER" to "Foam Rnr",
            "Nike Dunk Low 'Triple White'" to "Nike Dunk Low")
        for((title,expected)in samples) {
            assertEquals(expected,AdHeadline.fallback(title))
            assertNotNull(AdHeadline.validated(title,expected))
        }
    }
    @Test fun knownNounCannotBeRemovedOrSmartDistinctionLost() {
        assertNull(AdHeadline.validated("PUMA Speedcat OG Leather Sneakers Youth","PUMA Speedcat"))
        assertEquals("Smart Leather Shoes",AdHeadline.fallback("Smart Leather Shoes Black"))
        assertNull(AdHeadline.validated("Smart Leather Shoes Black","Leather Shoes"))
        assertNull(AdHeadline.validated("NIKE CALM MULE BLACK/BLACK","Premium Calm Mule"))
    }
    @Test fun unknownLongTitlesStillNeedAcceptedGroundedCopy() {
        try { AdHeadline.fallback("Premium Exclusive Signature Unknown Product Collection");fail("Unknown offering cannot receive an invented headline") }
        catch(_:AdHeadlineUnavailable) { }
    }
}
