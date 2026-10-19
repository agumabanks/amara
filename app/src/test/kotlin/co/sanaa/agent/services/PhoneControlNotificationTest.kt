package co.sanaa.agent.services

import android.app.Notification
import android.content.Intent
import android.provider.Settings
import co.sanaa.agent.permissions.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class PhoneControlNotificationTest {
    @Test fun disabledAndCrashedAccessHavePersistentActionWithoutRuntimeOrNetwork() {
        val service = Robolectric.buildService(AgentService::class.java).get()
        for (status in listOf(PermissionStatus.NEEDS_ACTION,PermissionStatus.BLOCKED)) {
            val notice = service.phoneControlNotification(PermissionDiagnosis("accessibility","Phone access",status,
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), "Reconnect Sanaa Agent in Android settings"))
            assertEquals("Amara is blocked: phone access",notice.extras.getString(Notification.EXTRA_TITLE))
            val text=notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
            assertTrue(text.contains("WhatsApp groups") && text.contains("TikTok"))
            assertTrue(notice.flags and Notification.FLAG_ONGOING_EVENT != 0)
            assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS,Shadows.shadowOf(notice.actions.single().actionIntent).savedIntent.action)
        }
    }
    @Test fun connectedAccessDoesNotLeaveAStaleRepairAction() {
        val service = Robolectric.buildService(AgentService::class.java).get()
        val notice = service.phoneControlNotification(PermissionDiagnosis("accessibility","Phone access",PermissionStatus.READY,null,"Active"))
        assertEquals("Amara is available",notice.extras.getString(Notification.EXTRA_TITLE))
        assertTrue(notice.actions.isNullOrEmpty())
        assertFalse(notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString().contains("blocked"))
    }
}
