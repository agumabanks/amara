package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class PostingAccountWarningTest {
    @Test fun warningsAndCaptchaStopWithoutDismissingOrSolving() {
        assertEquals("captcha_or_security_verification",PostingAccountWarning.reason(listOf("Security verification")))
        assertEquals("account_warning_or_block",PostingAccountWarning.reason(listOf("Account warning: repeated activity")))
        assertEquals("posting_rate_warning",PostingAccountWarning.reason(listOf("You're posting too fast. Try later.")))
    }
    @Test fun ordinaryProductCaptionsDoNotInventAccountWarnings() {
        assertNull(PostingAccountWarning.reason(listOf("Post","Warning signs available","Design a captcha for your website")))
    }
}
