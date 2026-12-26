package co.sanaa.agent.modules

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ServiceHeadlineFallbackTest {
    @Test fun observedCatalogueServiceNounsSurviveProviderFailureWithoutInventingCopy()=runBlocking {
        val offerings=mapOf(
            "Social Media Management - Growth (3 Platforms)" to "Social Media Management",
            "Mobile App Development Services" to "Mobile App Development",
            "Domain, Hosting and Business Email Setup (1 Year)" to "Business Email Setup",
            "Outdoor Billboard Design (Supplied to Landlord)" to "Outdoor Billboard Design",
            "UI/UX Design (App or Web Screens)" to "Ui/ux Design",
            "Number Stamps – Batch, Serial & Ref Numbers | Kampala Uganda" to "Number Stamps",
            "Menu Design Only (Digital, No Print)" to "Digital Menu Design",
            "Certificate Design & Printing (A4 Glossy)" to "Certificate Design",
            "Branded Chef Coats with Logo (Full White, Embroidered)" to "Branded Chef Coats")
        for((title,expected) in offerings) {
            val headline=AdHeadlinePlanner.choose(title){throw java.io.IOException("Synthetic provider outage")}
            assertEquals(expected,headline)
            assertNotNull(AdHeadline.validated(title,headline))
        }
    }
    @Test fun missingSourceWordsOrUnknownLongTitlesStillHold() {
        assertNull(AdHeadline.validated("Menu Design Only (Digital, No Print)","Free Menu Design"))
        assertTrue(runCatching {AdHeadline.fallback("An unfamiliar offering with no identified catalogue noun")}.isFailure)
    }
    @Test fun newServiceFallbacksDoNotRewriteHistoricalCreativeTitlesOrLoseVariantEvidence() {
        for(title in listOf("Branded Chef Coats with Logo (Full White, Embroidered)",
            "Domain, Hosting and Business Email Setup (1 Year)","Menu Design Only (Digital, No Print)")) {
            assertEquals(title,AdHeadline.historicalFallback(title))
        }
        assertEquals("Date Stamp",AdHeadline.historicalFallback("Sanaa Date Stamp"))
    }
}
