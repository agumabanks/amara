package co.sanaa.agent.api
import org.junit.Assert.*
import org.junit.Test
class FinanceOtpPolicyTest {
    @Test fun onlyValidFreshUgandanDeliveryIsAllowed() {
        assertTrue(FinanceOtpPolicy.valid("+256793802556","123456",30_000,600_000,1_000))
        assertFalse(FinanceOtpPolicy.valid("0793802556","123456",30_000,600_000,1_000))
        assertFalse(FinanceOtpPolicy.valid("+256793802556","12345",30_000,600_000,1_000))
        assertFalse(FinanceOtpPolicy.valid("+256793802556","123456",30_000,600_000,30_000))
        assertFalse(FinanceOtpPolicy.valid("+256793802556","123456",30_000,999,1_000))
        assertFalse(FinanceOtpPolicy.valid("+256793802556","123456",30_000,999_999_999,1_000))
    }
}
