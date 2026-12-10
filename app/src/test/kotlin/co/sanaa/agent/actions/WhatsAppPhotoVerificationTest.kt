package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppPhotoVerificationTest {
    @Test fun unrelatedTickDraftTruncatedCaptionAndWrongChatNeverProveAttachment() {
        assertFalse(WhatsAppPhotoVerification.evaluate("com.whatsapp", true, false, false, "delivered").verified)
        assertFalse(WhatsAppPhotoVerification.evaluate("com.whatsapp", true, true, false, "delivered").verified)
        assertFalse(WhatsAppPhotoVerification.evaluate("com.whatsapp", true, false, true, "delivered").verified)
        assertFalse(WhatsAppPhotoVerification.evaluate("com.whatsapp", false, true, true, "delivered").verified)
        assertFalse(WhatsAppPhotoVerification.evaluate("other.app", true, true, true, "delivered").verified)
    }
    @Test fun onlySupportedTransportStatesCanVerifyTheBoundPhoto() {
        for (status in listOf(null, "pending", "failed", "uploading", "unknown"))
            assertFalse(WhatsAppPhotoVerification.evaluate("com.whatsapp", true, true, true, status).verified)
        for (status in listOf("sent", "delivered", "read"))
            assertTrue(WhatsAppPhotoVerification.evaluate("com.whatsapp", true, true, true, status).verified)
    }
}
