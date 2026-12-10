package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class TikTokCommunityContextTest {
    @Test fun printingFallbackCannotRepresentAClothingShop() {
        assertFalse(TikTokCommunityContext.groundedFallback("printing",listOf("Cotton shirts UGX 50000","Leather shoes")))
        assertTrue(TikTokCommunityContext.groundedFallback("printing",listOf("Professional banner PRINTING service")))
    }
    @Test fun exactPhraseAndWordBoundariesAreRequired() {
        assertFalse(TikTokCommunityContext.groundedFallback("printing",listOf("No misprinting guarantee")))
        assertFalse(TikTokCommunityContext.groundedFallback("graphic design",listOf("Design review")))
        assertTrue(TikTokCommunityContext.groundedFallback("graphic design",listOf("Service: graphic design, brochures")))
        assertFalse(TikTokCommunityContext.groundedFallback("",listOf("anything")))
    }
}
