package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsSummaryTest {
    @Test fun sharedCycleSummaryReadsSavedControlsWithoutBootstrappingAutomation() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SecureConfig(context, useEncryptedPrefs = false)
        config.tikTokPostIntervalMinutes = 19
        config.whatsAppReplyDelaySeconds = 0
        OwnerPower(context).setOn(false)
        context.getSharedPreferences("business_activity_cycle", Context.MODE_PRIVATE)
            .edit().putBoolean("enabled", true).commit()
        val summary = AmaraSettings(context, config = config).getAll(includeManagerUpdates = false)
        assertEquals(false, summary["amaraOn"])
        assertEquals(true, summary["businessActivityCycleEnabled"])
        assertEquals(19, summary["youtubeIntervalMinutes"])
        assertEquals(0, summary["whatsAppReplyDelaySeconds"])
        assertFalse(summary.containsKey("managerPendingUpdates"))
    }

    @Test fun existingFullSnapshotStillIncludesManagerUpdates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AmaraSettings(context, useEncryptedPrefs = false)
        assertTrue(settings.getAll().containsKey("managerPendingUpdates"))
    }
}
