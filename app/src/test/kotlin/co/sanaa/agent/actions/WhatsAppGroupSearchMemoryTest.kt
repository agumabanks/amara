package co.sanaa.agent.actions

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class WhatsAppGroupSearchMemoryTest {
    @Test fun historicalFailureSeedsPickerAndExactSuccessIsRememberedPerGroup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("whatsapp_group_settings", 0).edit()
            .putString("g", """{"lastReason":"search_surface: unavailable"}""").commit()
        fun read() = WhatsAppGroupSearchMemory(context, "g", "Group")
        assertTrue(read().pickerFirst)
        read().apply { attemptedPicker = true; finish(false) }
        assertFalse(read().pickerFirst)
        read().apply { attemptedPicker = true; finish(true) }
        assertTrue(read().pickerFirst)
        read().finish(false)
        assertTrue(read().pickerFirst)
        assertFalse(WhatsAppGroupSearchMemory(context, "other", "Group").pickerFirst)
    }
}
