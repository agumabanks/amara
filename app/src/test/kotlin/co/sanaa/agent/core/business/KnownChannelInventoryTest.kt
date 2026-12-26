package co.sanaa.agent.core.business

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class KnownChannelInventoryTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    @Test fun installedLinkedInNeverBecomesAdOrPublishingAuthority() {
        val rows = KnownChannelInventory(context) { KnownChannelInventory.Presence.INSTALLED }.snapshot(1234)
        val linkedin = rows.single { it["channel"] == "LinkedIn" }
        assertEquals("INSTALLED",linkedin["presence"])
        assertEquals(false,linkedin["accountVerified"])
        assertEquals(false,linkedin["presenceGrantsPublishing"])
        assertEquals(false,linkedin["paidAdsAvailable"])
        assertEquals(1234L,linkedin["observedAt"])
    }
    @Test fun presenceIsRefreshedAndDisabledAndUnknownAreDistinct() {
        var presence = KnownChannelInventory.Presence.DISABLED
        val inventory = KnownChannelInventory(context) { presence }
        assertTrue(inventory.snapshot().all { it["presence"] == "DISABLED" })
        presence = KnownChannelInventory.Presence.NOT_AVAILABLE
        assertTrue(inventory.snapshot().all { it["presence"] == "NOT_AVAILABLE" })
        val broken = KnownChannelInventory(context) { error("Package manager unavailable") }
        assertTrue(broken.snapshot().all { it["presence"] == "UNKNOWN" })
    }
}
