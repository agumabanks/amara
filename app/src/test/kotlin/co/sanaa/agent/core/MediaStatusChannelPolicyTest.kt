package co.sanaa.agent.core

import org.junit.Assert.*
import org.junit.Test

class MediaStatusChannelPolicyTest {
    @Test fun mediaStatusRequiresCurrentShopAndLegacyTextStatusStaysHeld() {
        assertNull(BusinessChannelPolicy.shopBlocker(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, mapOf("shop_scope" to "1:2"), "1:2"))
        assertNotNull(BusinessChannelPolicy.shopBlocker(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, emptyMap(), "1:2"))
        assertNotNull(BusinessChannelPolicy.shopBlocker(CapabilityIds.POST_WHATSAPP_MEDIA_STATUS, mapOf("shop_scope" to "1:3"), "1:2"))
        assertNotNull(BusinessChannelPolicy.shopBlocker(CapabilityIds.POST_WHATSAPP_STATUS, mapOf("shop_scope" to "1:2"), "1:2"))
    }
}
