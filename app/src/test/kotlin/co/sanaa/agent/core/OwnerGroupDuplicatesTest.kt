package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class OwnerGroupDuplicatesTest {
    private fun entry(id:String,name:String="Synthetic group",isGroup:Boolean=true,send:Permission=Permission.ALLOW)=DirectoryEntry(
        id,name,null,emptySet(),isGroup,EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,
        CommercialConsent.UNKNOWN,mapOf(Operation.MONITOR to Permission.ALLOW,Operation.SEND to send),null,null)
    private fun store():ContactDirectoryStore {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("contact_directory.db")
        return ContactDirectoryStore(context)
    }
    @Test fun exactOwnerStatementIsRequiredAndQuestionsNegationsDoNotMatch() {
        val command="Confirm duplicate group entries are the same WhatsApp group: Synthetic group"
        assertEquals("Synthetic group",OwnerGroupDuplicates.target(command))
        assertNull(OwnerGroupDuplicates.target("Should I $command?"))
        assertNull(OwnerGroupDuplicates.target("Do not $command"))
    }
    @Test fun confirmationCollapsesSchedulingIdentityButKeepsRowsAndIdsAcrossReload() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        store().use { s ->
            s.upsert(entry("primary"));s.upsert(entry("origin"))
            assertEquals(2,s.listAll().size)
            s.confirmSameGroup("primary","origin","Synthetic group")
            assertEquals(listOf("primary"),s.listAll().map { it.id })
            assertEquals("primary",s.byId("origin")!!.id)
            assertEquals(Ambiguity.UNIQUE,s.byId("primary")!!.ambiguity)
            assertEquals(1,s.exactNameMatches("Synthetic group",true).size)
            assertTrue(s.listAmbiguous().isEmpty())
            s.readableDatabase.rawQuery("SELECT COUNT(*) FROM contacts",null).use { it.moveToFirst();assertEquals(2,it.getInt(0)) }
        }
        ContactDirectoryStore(context).use { s ->assertEquals("primary",s.byId("origin")!!.id);assertEquals(1,s.listAll().size) }
    }
    @Test fun observedDuplicateIdUpdatesTheConfirmedGroupWithoutCreatingAnotherSchedule() {
        store().use { s ->
            s.upsert(entry("primary"));s.upsert(entry("origin"));s.confirmSameGroup("primary","origin","Synthetic group")
            assertEquals("primary",s.upsert(entry("origin").copy(lastVerifiedAt=20L)).id)
            assertEquals(1,s.listAll().size)
            assertEquals(20L,s.byId("primary")!!.lastVerifiedAt)
            assertThrows(IllegalArgumentException::class.java) { s.upsert(entry("origin","Different group")) }
        }
    }
    @Test fun explicitDenialsSurviveAndNoNewPermissionIsInvented() {
        store().use { s ->
            s.upsert(entry("primary"));s.upsert(entry("origin",send=Permission.DENY))
            val merged=s.confirmSameGroup("primary","origin","Synthetic group")
            assertFalse(merged.canSend);assertEquals(Permission.DENY,merged.permissions[Operation.SEND])
            assertFalse(merged.canWrite)
        }
    }
    @Test fun personsDifferentNamesThirdCandidatesAndRevokedEntriesCannotBeCombined() {
        store().use { s ->
            s.upsert(entry("a"));s.upsert(entry("b"));s.upsert(entry("c"))
            assertThrows(IllegalArgumentException::class.java) { s.confirmSameGroup("a","b","Synthetic group") }
            assertEquals(3,s.listAll().size)
        }
        store().use { s ->
            s.upsert(entry("a"));s.upsert(entry("b",isGroup=false))
            assertThrows(IllegalArgumentException::class.java) { s.confirmSameGroup("a","b","Synthetic group") }
        }
        store().use { s ->
            s.upsert(entry("a"));s.upsert(entry("b","Different group"))
            assertThrows(IllegalArgumentException::class.java) { s.confirmSameGroup("a","b","Synthetic group") }
        }
        store().use { s ->
            s.upsert(entry("a"));s.upsert(entry("b").copy(revocationEvidence="owner revoked"))
            assertThrows(IllegalArgumentException::class.java) { s.confirmSameGroup("a","b","Synthetic group") }
        }
    }
    @Test fun aLaterUnconfirmedIdentityStillBlocksNameResolution() {
        store().use { s ->
            s.upsert(entry("a"));s.upsert(entry("b"));s.confirmSameGroup("a","b","Synthetic group")
            s.upsert(entry("new-origin"))
            assertEquals(2,s.exactNameMatches("Synthetic group",true).size)
            assertEquals(Ambiguity.AMBIGUOUS_NAME,s.byId("a")!!.ambiguity)
            assertEquals(Ambiguity.AMBIGUOUS_NAME,s.byId("new-origin")!!.ambiguity)
        }
    }

    @Test fun laterConfirmationAndOldNotificationsRetainTheOwnersCurrentBinding() {
        store().use { s ->
            s.upsert(entry("first"));s.upsert(entry("second"))
            s.confirmSameGroup("first", "second", "Synthetic group")
            s.upsert(entry("third"))
            assertEquals(mapOf("first" to "third", "third" to "first"), OwnerGroupDuplicates.reviewPairs(s.listAll()))
            s.confirmSameGroup("third", "first", "Synthetic group")
            assertEquals("third", s.byId("second")!!.id)
            val renamed = s.byId("third")!!.copy(displayName = "Renamed group", aliases = setOf("Synthetic group"))
            s.upsert(renamed)
            s.upsert(entry("second"))
            assertEquals("Renamed group", s.byId("second")!!.displayName)
            assertEquals(listOf("third"), s.listAll().map { it.id })
        }
    }
}
