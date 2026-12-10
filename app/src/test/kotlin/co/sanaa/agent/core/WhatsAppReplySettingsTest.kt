package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WhatsAppReplySettingsTest {
    @Test fun replyWaitChoicesPersistThroughTheSettingsBridge() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AmaraSettings(context, useEncryptedPrefs = false)
        assertEquals(30, settings.getAll()["whatsAppReplyDelaySeconds"])
        for (seconds in listOf(0, 30, 60)) {
            assertTrue(settings.set("whatsAppReplyDelaySeconds", seconds))
            assertEquals(seconds, AmaraSettings(context, useEncryptedPrefs = false)
                .getAll()["whatsAppReplyDelaySeconds"])
        }
        assertTrue(settings.set("whatsAppReplyDelaySeconds", 15))
        assertEquals(30, AmaraSettings(context, useEncryptedPrefs = false)
            .getAll()["whatsAppReplyDelaySeconds"])
    }
}
