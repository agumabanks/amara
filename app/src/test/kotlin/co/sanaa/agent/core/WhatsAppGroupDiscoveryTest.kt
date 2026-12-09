package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class WhatsAppGroupDiscoveryTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    private fun store():ContactDirectoryStore {
        context.deleteDatabase("contact_directory.db")
        context.getSharedPreferences("whatsapp_group_discovery",Context.MODE_PRIVATE).edit().clear().commit()
        return ContactDirectoryStore(context)
    }
    @Test fun discoveringGroupsStagesResultsAndAddingNeverGrantsContactPermissions() {
        store().use { store ->
            val directory=ContactDirectory(store)
            val discovery=WhatsAppGroupDiscovery(context) { 1000L }
            discovery.record(listOf("Trade group","You","Truncated…"),emptySet(),true)
            assertTrue(directory.listAll().isEmpty())
            val saved=discovery.add(directory,"Trade group",observed=true)
            assertFalse(saved.canMonitor);assertFalse(saved.canReply);assertFalse(saved.canSend);assertFalse(saved.canWrite)
            assertTrue(co.sanaa.agent.modules.WhatsAppGroupSettings(context).row(saved)["originVerified"]==true)
            assertEquals(saved.id,discovery.add(directory,"Trade group",observed=true).id)
            assertEquals(1,directory.listAll().size)
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Not observed",observed=true) }
            val manual=discovery.add(directory,"Manually named group",observed=false)
            assertNull(manual.lastVerifiedAt);assertEquals(EntrySource.OWNER_CREATED,manual.source)
            assertFalse(manual.canSend)
            val groups=discovery.snapshot(directory)["groups"] as List<*>
            assertEquals(1,groups.size)
            assertEquals("managed",(groups.single() as Map<*,*>)["state"])
        }
    }
    @Test fun staleOrDuplicatedScanCannotAddAnObservedGroupOrGuessBetweenSavedIdentities() {
        store().use { store ->
            var at=1000L
            val directory=ContactDirectory(store)
            val discovery=WhatsAppGroupDiscovery(context) { at }
            discovery.record(listOf("Trade group"),setOf("trade group"),true)
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Trade group",true) }
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Trade group",false) }
            assertTrue(directory.listAll().isEmpty())
            discovery.record(listOf("Trade group"),emptySet(),false)
            at+=16*60_000L
            assertEquals(false,discovery.snapshot(directory)["fresh"])
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Trade group",true) }
            at=1000L;discovery.record(listOf("Trade group"),emptySet(),true)
            val first=discovery.add(directory,"Trade group",true)
            directory.upsert(first.copy(id="other"))
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Trade group",true) }
        }
    }
    @Test fun restoreRequiresOwnerAdditionAndKeepsAdsOffAndOtherRevocationsIntact() {
        store().use { store ->
            val directory=ContactDirectory(store)
            val discovery=WhatsAppGroupDiscovery(context) { 1000L }
            val first=discovery.add(directory,"Trade group",false)
            directory.authorizeLevel(first.id,ContactPermission.FULL)
            directory.revokeAll(first.id,WhatsAppGroupDiscovery.REMOVED)
            discovery.record(listOf("Trade group"),emptySet(),true)
            assertEquals(WhatsAppGroupDiscovery.REMOVED,directory.byId(first.id)!!.revocationEvidence)
            val restored=discovery.add(directory,"Trade group",true)
            assertEquals(first.id,restored.id);assertNull(restored.revocationEvidence)
            assertFalse(restored.canMonitor);assertFalse(restored.canReply);assertFalse(restored.canSend);assertFalse(restored.canWrite)
            directory.revokeAll(first.id,"Owner revoked access")
            discovery.record(listOf("Trade group"),emptySet(),true)
            assertThrows(IllegalStateException::class.java) { discovery.add(directory,"Trade group",true) }
            assertEquals("Owner revoked access",directory.byId(first.id)!!.revocationEvidence)
        }
    }
}
