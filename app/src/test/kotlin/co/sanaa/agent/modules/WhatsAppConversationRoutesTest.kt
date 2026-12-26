package co.sanaa.agent.modules

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.WhatsAppSessionGuard
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppConversationRoutesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val state get() = context.getSharedPreferences("whatsapp_session_review",0)
    private val routes = WhatsAppConversationRoutes
    private val guard = WhatsAppSessionGuard

    @Before fun reset() {
        state.edit().clear().commit()
        guard.invalidateHome()
        routes.clearSession()
    }

    private fun notification(at: Long, creator: String = "com.whatsapp"): Notification {
        val token = PendingIntent.getActivity(context, 1, Intent("synthetic"), PendingIntent.FLAG_IMMUTABLE)
        shadowOf(token).setCreatorPackage(creator)
        val sender = android.app.Person.Builder().setName("Synthetic").build()
        return Notification.Builder(context, "test").setShortcutId("shortcut")
            .setContentIntent(token).setStyle(Notification.MessagingStyle("Owner")
                .addMessage("Question", at, sender)).build()
    }

    private fun register(messageAt: Long, postAt: Long, creator: String = "com.whatsapp"): String {
        val notice = notification(messageAt, creator)
        val posted = StatusBarNotification("com.whatsapp", "com.whatsapp", 1, "tag", 1000, 1, 0,
            notice, android.os.Process.myUserHandle(), postAt)
        return routes.register(context, posted, WhatsAppNotificationParser.parseAll(notice).single())
    }

    @Test fun lossAndReviewRetireTheOriginalRouteAndPreventReconstruction() {
        val old = System.currentTimeMillis()-1000L
        val id = register(old, old)
        assertTrue(routes.available(id))
        assertNotNull(routes.routeIdentityHash(id))
        assertTrue(guard.latch(context))
        assertFalse(routes.open(id))
        assertNull(routes.routeIdentityHash(id))
        assertEquals(id, register(old, old))
        assertFalse(routes.openWithIdentity(id, "Synthetic", "com.whatsapp"))
        guard.sawHome(context, 1)
        guard.recordReview(context, "shop", guard.reviewRequest(context,"shop",2), 3)
        assertTrue(guard.lastReviewedAt(context) >= old)
        assertFalse(routes.available(id))
        assertEquals(id, register(old, System.currentTimeMillis()))
        assertFalse(routes.available(id))
    }

    @Test fun listenerRefreshRequiresBothOriginalTimesAfterReviewAndValidCreator() {
        val now = System.currentTimeMillis()
        val cutoff = now-10000
        state.edit().putLong("reviewed_at", cutoff).commit()
        for (pair in listOf(cutoff to now, now to cutoff, 0L to now, now to 0L, now+60000 to now)) {
            assertFalse(routes.available(register(pair.first, pair.second)))
        }
        assertFalse(routes.available(register(now, now, "com.whatsapp.w4b")))
        val id = register(now, now)
        assertTrue(routes.available(id))
        assertFalse(routes.openWithIdentity(id, "Other", "com.whatsapp"))
        assertFalse(routes.openWithIdentity(id, "Synthetic", "com.whatsapp.w4b"))
        assertTrue(routes.openWithIdentity(id, "Synthetic", "com.whatsapp"))
    }

    @Test fun accessibilityEchoRetainsReceiptIdentityWithoutRevivingEarlierLaunchIntent() {
        val now = System.currentTimeMillis()
        state.edit().putLong("reviewed_at", now-5000L).commit()
        fun read(at: Long) = WhatsAppAccessibilityIntake.read(context, notification(at), now).single()
        val stale = read(now-10000L)
        assertFalse(routes.available(stale.conversationIdentity))
        val fresh = read(now-1000L)
        assertEquals(stale.conversationIdentity, fresh.conversationIdentity)
        assertTrue(routes.available(fresh.conversationIdentity))
        guard.latch(context)
        assertFalse(routes.available(read(now).conversationIdentity))
    }

    @Test fun launchRechecksTheGuardEvenForAnAlreadyCachedIntent() {
        val now = System.currentTimeMillis()
        val id = register(now, now)
        assertTrue(routes.available(id))
        // Simulate an incident that did not call clearSession().
        state.edit().putString("incident","held").commit()
        assertFalse(routes.open(id))
        state.edit().remove("incident").commit()
        assertFalse(routes.available(id))
        assertTrue(routes.available(register(now,now)))
        state.edit().putLong("reviewed_at",now).commit()
        assertFalse(routes.openWithIdentity(id,"Synthetic","com.whatsapp"))
    }

    @Test fun expiredNotificationCannotExtendItsOwnLifetimeByReposting() {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        assertFalse(routes.available(register(now-day,now)))
        val id = register(now-1000,now)
        assertTrue(routes.available(id,now+day-1001))
        assertFalse(routes.available(id,now+day-1000))
    }
}
