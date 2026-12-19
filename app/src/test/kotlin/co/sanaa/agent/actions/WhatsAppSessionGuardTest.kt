package co.sanaa.agent.actions

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class WhatsAppSessionGuardTest {
    private val guard = WhatsAppSessionGuard
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun reset() {
        context.getSharedPreferences("whatsapp_session_review",0).edit().clear().commit()
        guard.invalidateHome()
    }

    @Test fun oneIncidentPerEpisodeAndNoSearchRecovery() {
        val actions = AccessibilityActions(context)
        var calls = 0
        val opened = runBlocking {
            WhatsAppGroupNavigation.recoverSearchSurface(
                lookup = { calls++; assertTrue(guard.latch(context)); false },
                failure = { actions.lastWhatsAppNavigationFailure }, permitted = { true },
                settle = { fail("Unexpected retry") }, exact = { false })
        }
        assertFalse(opened)
        assertEquals(1, calls)
        assertEquals(guard.REASON, actions.lastWhatsAppNavigationFailure)
        assertFalse(guard.latch(context))
        assertFalse(runBlocking { actions.openWhatsAppGroup("g", "Group") })
        assertFalse(actions.openWhatsAppChat("123", "test"))
        assertTrue(guard.held(context))
    }

    @Test fun ownerCanReleaseOnlyAfterFreshHomeForSameShopAndEpisode() {
        guard.latch(context)
        assertTrue(runCatching { guard.reviewRequest(context,"shop",1L) }.isFailure)
        guard.sawHome(context, 500L)
        val first = guard.reviewRequest(context,"shop",510L)
        assertTrue(guard.held(context))
        assertTrue(runCatching { guard.recordReview(context, "other", first, 520L) }.isFailure)
        assertFalse(guard.latch(context))
        guard.sawHome(context, 600L)
        assertTrue(runCatching { guard.recordReview(context,"shop",first,610L) }.isFailure)
        assertTrue(guard.held(context))
        val current = guard.reviewRequest(context,"shop",620L)
        guard.recordReview(context, "shop",current,630L)
        assertFalse(guard.held(context))
        assertNotNull(guard.workBlocker(context, 1L))
        assertNull(guard.workBlocker(context, Long.MAX_VALUE))
        assertTrue(runCatching { guard.recordReview(context,"shop",current,640L) }.isFailure)
        assertTrue(guard.latch(context))
    }

    @Test fun lateReadmissionCannotRefreshOldOrUndatedNotificationAfterReview() {
        val later = Long.MAX_VALUE
        assertNull(guard.workBlocker(context, later, later, 0L))
        guard.latch(context)
        assertEquals(guard.REASON, guard.workBlocker(context, later, later, later))
        guard.sawHome(context, 100L)
        val request = guard.reviewRequest(context, "shop", 120L)
        guard.recordReview(context, "shop", request, 130L)
        assertNotNull(guard.workBlocker(context, later, later, 1L))
        assertNotNull(guard.workBlocker(context, later, 1L, later))
        assertNotNull(guard.workBlocker(context, later, later, 0L))
        assertNull(guard.workBlocker(context, later, later, later))
    }

    @Test fun restartExpiryAndClockReversalPreserveHold() {
        guard.latch(context)
        guard.sawHome(context,500L)
        assertTrue(runCatching { guard.reviewRequest(context,"shop",490L) }.isFailure)
        assertTrue(runCatching { guard.reviewRequest(context,"shop",300501L) }.isFailure)
        guard.invalidateHome()
        assertTrue(runCatching { guard.reviewRequest(context,"shop",550L) }.isFailure)
        assertEquals(guard.REASON, guard.workBlocker(context, 999L))
    }
}
