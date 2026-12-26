package co.sanaa.agent.modules

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppAccessibilityIntakeTest {
    @Test fun onlyFreshOwnedStructuredRouteQualifies() {
        assertTrue(WhatsAppAccessibilityIntake.eligible("com.whatsapp","com.whatsapp","chat",1000,2000))
        for (creator in listOf(null,"other.app"))
            assertFalse(WhatsAppAccessibilityIntake.eligible("com.whatsapp",creator,"chat",1000,2000))
        assertFalse(WhatsAppAccessibilityIntake.eligible("other.app","com.whatsapp","chat",1000,2000))
        assertFalse(WhatsAppAccessibilityIntake.eligible("com.whatsapp","com.whatsapp","",1000,2000))
        for (at in listOf(0L,3_600_003L,1L))
            assertFalse(WhatsAppAccessibilityIntake.eligible("com.whatsapp","com.whatsapp","chat",at,3_600_002))
    }
    @Test fun listenerAndAccessibilityShareTheSameEventDespiteDifferentEnvelopeKeys() {
        val listener=WhatsAppConversationRoutes.identity("verified-shortcut","android-key",false)
        val fallback=WhatsAppConversationRoutes.identity("verified-shortcut","",false)
        assertEquals(listener,fallback)
        val event=WhatsAppInbound("Same label","Question","Same label",false,messageTimestamp=1234,conversationIdentity=listener)
        assertEquals(event.signature,event.copy(conversationIdentity=fallback).signature)
        assertNotEquals(event.signature,event.copy(conversationIdentity=WhatsAppConversationRoutes.identity("other-shortcut","",false)).signature)
    }
    @Test fun structuredFallbackUsesOriginalEventAndRejectsUnownedOrSummaryNotifications() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val intent=PendingIntent.getActivity(context,1,Intent("synthetic"),PendingIntent.FLAG_IMMUTABLE)
        shadowOf(intent).setCreatorPackage("com.whatsapp")
        val person=android.app.Person.Builder().setName("Synthetic sender").build()
        val style=Notification.MessagingStyle("Owner").addMessage("Synthetic question",1000,person)
        val notification=Notification.Builder(context,"test").setShortcutId("synthetic-shortcut")
            .setContentIntent(intent).setStyle(style).build()
        val captured=WhatsAppAccessibilityIntake.read(context,notification,2000).single()
        assertEquals(1000L,captured.messageTimestamp)
        assertEquals("Synthetic question",captured.message)
        val expected=WhatsAppNotificationParser.parseAll(notification).single().copy(
            conversationIdentity=WhatsAppConversationRoutes.identity("synthetic-shortcut","listener-key",false))
        assertEquals(expected.signature,captured.signature)
        assertTrue(WhatsAppAccessibilityIntake.read(context,notification,3_601_001).isEmpty())
        notification.flags=notification.flags or Notification.FLAG_GROUP_SUMMARY
        assertTrue(WhatsAppAccessibilityIntake.read(context,notification,2000).isEmpty())
        notification.flags=notification.flags and Notification.FLAG_GROUP_SUMMARY.inv()
        shadowOf(intent).setCreatorPackage("other.app")
        assertTrue(WhatsAppAccessibilityIntake.read(context,notification,2000).isEmpty())
    }
}
