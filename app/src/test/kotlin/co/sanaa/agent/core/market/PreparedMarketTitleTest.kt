package co.sanaa.agent.core.market

import org.junit.Assert.*
import org.junit.Test

class PreparedMarketTitleTest {
    @Test fun reusableTitleKeepsModelConditionUnitAndSimilarityRules() {
        val base=MarketEvidence.Title("Laser Printer 123")
        fun matches(value:String)=MarketEvidence.comparable(base,MarketEvidence.Title(value))
        assertTrue(matches("Original laser printer 123 for sale Kampala"))
        assertTrue(matches("laser printer 123 black white"))
        assertFalse(matches("laser printer 123 black white colour"))
        assertFalse(matches("laser printer 124"))
        assertFalse(matches("Used laser printer 123"))
        assertFalse(matches("laser printer 123 per day"))
        assertTrue(MarketEvidence.comparable(" Stamp ", "stamp"))
        assertFalse(MarketEvidence.comparable("Stamp", "Stamp for sale"))
        assertTrue(MarketEvidence.comparable("printer ink packs", "printer ink packs"))
        assertFalse(MarketEvidence.comparable("printer ink packs", "printer ink"))
    }
}
