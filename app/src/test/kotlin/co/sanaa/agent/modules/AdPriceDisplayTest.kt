package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class AdPriceDisplayTest {
    @Test fun artworkPriceSeparatesQualificationAmountAndUnitWithoutGuessingTerms() {
        assertEquals(AdPriceDisplay.Parts("From", "100,000/=", "per piece"),
            AdPriceDisplay.parts("From UGX 100,000 per piece"))
        assertEquals(AdPriceDisplay.Parts("From", "100,000/=", "/ pc"),
            AdPriceDisplay.parts("From 100,000/= / pc"))
        assertEquals(AdPriceDisplay.Parts("", "50,000/=", "each"),
            AdPriceDisplay.parts("USh 50000 each"))
        for (price in listOf("USD 100", "USD 100000/=", "UGX 100,000 deposit", "100000",
                "UGX 1,00", "0/=", "UGX 5.50", "UGX 100,000 – 200,000", "Ask for price"))
            assertEquals(AdPriceDisplay.Parts("", price, ""), AdPriceDisplay.parts(price))
    }
    @Test fun ugandaShillingPriceUsesAmountThenCurrencyWithoutChangingForeignOrQualifiedTerms() {
        for (price in listOf("UGX 100,000","USh 100000","Shs 100,000","100000/=","100000 /="," 100,000/= "))
            assertEquals("100,000/=",AdPriceDisplay.format(price))
        for (price in listOf("100,000/=","USD 100","UGX 100,000 deposit","From UGX 100,000","UGX 1,00","UGX 0","UGX 5.50","100000/= deposit","100,00/=","USD 100000/=","0/=","999999999999999999999999/=","100000"))
            assertEquals(price,AdPriceDisplay.format(price))
    }
}
