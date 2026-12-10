package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test

class AdPriceDisplayTest {
    @Test fun ugandaShillingPriceUsesAmountThenCurrencyWithoutChangingForeignOrQualifiedTerms() {
        for (price in listOf("UGX 100,000","USh 100000","Shs 100,000","100000/=","100000 /="," 100,000/= "))
            assertEquals("100,000/=",AdPriceDisplay.format(price))
        for (price in listOf("100,000/=","USD 100","UGX 100,000 deposit","From UGX 100,000","UGX 1,00","UGX 0","UGX 5.50","100000/= deposit","100,00/=","USD 100000/=","0/=","999999999999999999999999/=","100000"))
            assertEquals(price,AdPriceDisplay.format(price))
    }
}
