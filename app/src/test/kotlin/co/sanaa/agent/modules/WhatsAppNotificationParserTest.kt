package co.sanaa.agent.modules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppNotificationParserTest {
    @Test fun customerQuestionMentioningAMissedCallIsStillAQuestion() {
        listOf("I missed your call, is the printer available?", "Please check my missed call", "Missed call about the delivery")
            .forEach { assertFalse(it, WhatsAppNotificationParser.isMissedCallEvent(it)) }
        listOf("Missed voice call", "Missed video call", "Missed call", "2 missed calls")
            .forEach { assertTrue(it, WhatsAppNotificationParser.isMissedCallEvent(it)) }
        assertFalse(WhatsAppNotificationParser.parseAccessibility("Customer: Missed call about the delivery")!!.isMissedCall)
    }
    @Test fun notificationCountsDoNotChangeGroupIdentity() {
        org.junit.Assert.assertEquals("Naalya E-Trade", WhatsAppNotificationParser.cleanConversationTitle("Naalya E-Trade (7 messages)"))
        org.junit.Assert.assertEquals("Club (2026)", WhatsAppNotificationParser.cleanConversationTitle("Club (2026)"))
        org.junit.Assert.assertEquals("Naalya E-Trade", WhatsAppInbound("Ann", "Hi", "Naalya E-Trade (1 message)", true).target)
    }
    @Test fun repeatedWordsInNewEventsAreNotPermanentDuplicates() {
        org.junit.Assert.assertNotEquals(
            WhatsAppInbound("Ann", "Hi", "Ann", false, messageTimestamp = 100).signature,
            WhatsAppInbound("Ann", "Hi", "Ann", false, messageTimestamp = 200).signature,
        )
    }

    @Test fun nonConversationalNotificationsAreRejected() {
        listOf(
            "Liked your status",
            "Reacted 👍 to \"hello\"",
        ).forEach { assertTrue(it, WhatsAppNotificationParser.isNonConversationalEvent(it)) }
    }

    @Test fun realCustomerWordsRemainActionable() {
        listOf("Is it available?", "It’s back", "I sent a voice message yesterday")
            .forEach { assertFalse(it, WhatsAppNotificationParser.isNonConversationalEvent(it)) }
    }
    @Test fun mediaOnlyClientInputIsRetainedForReviewRatherThanIgnoredOrInvented() {
        for(text in listOf("Voice message","Photo","📷 Sent a photo","📷 Sent 2 photos","Sent 12 photos","📹 Sent 2 videos","Audio","🎤 Voice message (0:22)","Video (1:30)","Sticker")) {
            assertFalse(WhatsAppNotificationParser.isNonConversationalEvent(text))
            assertTrue(WhatsAppNotificationParser.isUnreadableMedia(text))
        }
        assertFalse(WhatsAppNotificationParser.isUnreadableMedia("Photo: I need this in blue"))
        assertFalse(WhatsAppNotificationParser.isUnreadableMedia("I sent 2 photos yesterday"))
        assertFalse(WhatsAppNotificationParser.isUnreadableMedia("📷 Sent 2 photos for the blue design"))
        assertTrue(WhatsAppNotificationParser.isNonConversationalEvent("Liked your status"))
    }
}
