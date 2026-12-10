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
class WhatsAppStatusSettingsTest {
    @Test fun statusPermissionDefaultsOffAndIntervalPersists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = AmaraSettings(context, useEncryptedPrefs = false)
        assertEquals(false, settings.getAll()["whatsAppStatusEnabled"])
        assertEquals(120, settings.getAll()["whatsAppStatusIntervalMinutes"])
        assertTrue(settings.set("whatsAppStatusEnabled", true))
        assertTrue(settings.set("whatsAppStatusIntervalMinutes", 240))
        val reopened = AmaraSettings(context, useEncryptedPrefs = false)
        assertEquals(true, reopened.getAll()["whatsAppStatusEnabled"])
        assertEquals(240, reopened.getAll()["whatsAppStatusIntervalMinutes"])
        assertTrue(settings.set("whatsAppStatusIntervalMinutes", 1))
        assertEquals(30, reopened.getAll()["whatsAppStatusIntervalMinutes"])
    }
}
