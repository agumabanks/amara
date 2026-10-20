package co.sanaa.agent.modules

import android.app.Notification
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppStatusStickerNoticeTest {
    private val notice = "Reacted to your status using your 😍 sticker"
    private fun extras(text: String) = Bundle().apply {
        putCharSequence(Notification.EXTRA_TITLE,"Synthetic person")
        putCharSequence(Notification.EXTRA_TEXT,text)
    }
    @Test fun observedStatusStickerWordingIsNotAnIncomingBuyerMessage() {
        assertTrue(WhatsAppNotificationParser.isStatusStickerReaction(notice))
        assertTrue(WhatsAppNotificationParser.isNonConversationalEvent(notice))
        assertNull(WhatsAppNotificationParser.parse(extras(notice)))
    }
    @Test fun realEmojiMessageIsStillAnIncomingBuyerMessage() {
        for (text in listOf("😍", "❤️", "Please make this sticker 😍", "I reacted to your status, is it available?")) {
            assertFalse(text,WhatsAppNotificationParser.isStatusStickerReaction(text))
            assertNotNull(text,WhatsAppNotificationParser.parse(extras(text)))
        }
    }
    @Test fun appendedCustomerWordsAndPlainWordsCannotMatchTheSystemTemplate() {
        for (text in listOf(notice+" Is it available?", "Reacted to your status using your printer sticker",
            "Reacted to your status using your sticker", "Reacted to your status using your ? sticker"))
            assertFalse(text,WhatsAppNotificationParser.isStatusStickerReaction(text))
    }
    @Test fun ExactSystemTemplateAcceptsEmojiModifiersAndSelectorsWithoutText() {
        for (emoji in listOf("😍","❤️","👍🏽","👨‍👩‍👧"))
            assertTrue(emoji,WhatsAppNotificationParser.isStatusStickerReaction("Reacted to your status using your $emoji sticker"))
    }
    @Test fun structuredStickerNoticeIsRetainedAsNonCustomerDiscardReason() {
        val n=Notification().apply { extras=extras(notice) }
        assertTrue(WhatsAppNotificationParser.parseAll(n).isEmpty())
        assertEquals(listOf("non_customer_notification"),WhatsAppNotificationParser.discardedReasons(n))
    }
}
