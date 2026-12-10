package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class AdHeadlineTest {
    @Test fun swimmingGogglesKeepTheirCompleteOfferingNoun() {
        val title="Black Green Swimming Goggles"
        assertEquals("Swimming Goggles",AdHeadline.fallback(title))
        assertNull(AdHeadline.validated(title,"Black Green Goggles"))
        assertEquals("Green Swimming Goggles",AdHeadline.validated(title,"Green Swimming Goggles"))
    }
    @Test fun selfInkingCatalogueStampDoesNotRequireModelAvailability() {
        val title = "Self-Inking Stamp - CONFIDENTIAL - Red Ink"
        val headline = AdHeadline.fallback(title)
        assertEquals("Self-inking Stamp", headline)
        assertEquals(headline, AdHeadline.validated(title, headline))
        assertNull(AdHeadline.validated(title, "Red Ink"))
    }
    @Test fun smartCardsAlwaysKeepTheirProductIdentity() {
        val title="Sanaa Smart Business Cards"
        assertEquals("Smart Business Cards", AdHeadline.fallback(title))
        assertNull(AdHeadline.validated(title,"Sanaa Smart"))
        assertNull(AdHeadline.validated(title,"Business Cards"))
        assertEquals("Smart Business Cards",AdHeadline.validated(title,"Smart Business Cards"))
    }
    @Test fun twoWordsWinWhenThirdWordOnlyAddsTheBrand() {
        assertEquals("Date Stamp", AdHeadline.fallback("Sanaa Date Stamp"))
        assertNull(AdHeadline.validated("Sanaa Date Stamp", "Sanaa Date Stamp"))
        assertNull(AdHeadline.validated("Sanaa Date Stamp", "Stamp Date"))
        assertEquals("Date Stamp", AdHeadline.validated("Sanaa Date Stamp", "Date Stamp"))
        assertEquals("Smart Business Cards", AdHeadline.fallback("Sanaa Smart Business Cards"))
        assertNull(AdHeadline.validated("Sanaa Smart Business Cards", "Sanaa Business Cards"))
    }
    @Test fun cannotInventClaimsOrReplaceAnUnknownProduct() {
        assertNull(AdHeadline.validated("Office Chair","Best Ergonomic Office Chair"))
        assertNull(AdHeadline.validated("Sanaa Solar Water Pump","Sanaa Solar"))
        assertNull(AdHeadline.validated("Sanaa Solar Water Pump","Solar Water Pump Sanaa"))
        assertEquals("Solar Water Pump",AdHeadline.validated("Sanaa Solar Water Pump","Solar Water Pump"))
        assertEquals("Office Chair",AdHeadline.fallback("Office Chair Deluxe"))
    }
    @Test fun rejectedCatalogueOfferingsHaveGroundedFallbackWithoutDroppingTheirIdentity() {
        val refill="Stamp Ink Refill - Black - 30ml"
        assertEquals("Stamp Ink Refill",AdHeadline.fallback(refill))
        assertEquals("Stamp Ink Refill",AdHeadline.validated(refill,"Stamp Ink Refill"))
        assertNull(AdHeadline.validated(refill,"Black Ink"))
        val labels="Branded Product Labels (Roll Labels for Bottles, Jars, Bags)"
        assertEquals("Product Labels",AdHeadline.fallback(labels))
        assertEquals("Product Labels",AdHeadline.validated(labels,"Product Labels"))
        assertNull(AdHeadline.validated(labels,"Labels Bags"))
        assertNull(AdHeadline.validated(labels,"Best Product Labels"))
        try { AdHeadline.fallback("Beans"); fail("Do not invent an adjective to satisfy a word count") }
        catch (_:AdHeadlineUnavailable) { }
    }

    @Test fun footwearHeadlinesKeepGroundedBrandsAndSchoolIdentity() {
        assertEquals("Nike Leather Sneakers", AdHeadline.fallback("Nike Leather Sneakers - White 42"))
        assertEquals("School Shoes", AdHeadline.fallback("Black School Shoes for boys"))
        assertEquals("Nike Leather Sneakers", AdHeadline.validated("Nike Leather Sneakers - White 42", "Nike Leather Sneakers"))
        assertNull(AdHeadline.validated("Leather Sneakers - White 42", "Nike Leather Sneakers"))
        assertNull(AdHeadline.validated("Nike Leather Sneakers", "Best Leather Sneakers"))
        assertNull(AdHeadline.validated("Black School Shoes", "Black Shoes"))
    }

}
