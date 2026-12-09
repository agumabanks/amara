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
class OwnerGroupPromotionsTest {
    private fun entry(id:String,name:String="Sales group",send:Permission=Permission.ALLOW)=DirectoryEntry(
        id,name,null,emptySet(),true,EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,
        CommercialConsent.UNKNOWN,mapOf(Operation.SEND to send),null,null)
    @Test fun bulkAdmissionDoesNotGrantAccessGuessDuplicateGroupsOrPostToSelf() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("contact_directory.db")
        ContactDirectoryStore(context).use { store ->
            val directory=ContactDirectory(store)
            val allowed=directory.upsert(entry("a"))
            assertTrue(OwnerGroupPromotions.eligible(allowed,directory))
            val off=directory.upsert(entry("off","No ads",Permission.DENY))
            assertFalse(OwnerGroupPromotions.eligible(off,directory))
            assertFalse(OwnerGroupPromotions.eligible(directory.upsert(entry("self","You")),directory))
            directory.upsert(entry("duplicate"))
            assertFalse(OwnerGroupPromotions.eligible(directory.byId("a")!!,directory))
            assertFalse(OwnerGroupPromotions.eligible(directory.byId("duplicate")!!,directory))
            assertEquals(Permission.DENY,directory.byId("off")!!.permissions[Operation.SEND])
        }
    }
    @Test fun manualBatchRechecksPreSendFailuresButHoldsUncertainAndMismatchedReceipts() {
        val group=entry("a")
        fun row(state:String)=mapOf<String,Any>("lastWorkKey" to "prior", "lastDispatchState" to state)
        for (state in listOf("NOT_STARTED","CANCELLED","EXPIRED","FAILED"))
            assertTrue(state,OwnerGroupPromotions.canRecheck(group,row(state),null))
        for (state in listOf("UNCERTAIN","VERIFICATION_PENDING","ACTING","UNKNOWN","VERIFIED"))
            assertFalse(state,OwnerGroupPromotions.canRecheck(group,row(state),null))
        val verified=SideEffectTransaction("prior",CapabilityIds.BROADCAST_GROUP_WHATSAPP,group.displayName,
            "hash",null,SideEffectState.VERIFIED,1L,2L,"Observed sent bubble")
        assertTrue(OwnerGroupPromotions.canRecheck(group,row("VERIFIED"),verified))
        assertFalse(OwnerGroupPromotions.canRecheck(group,row("VERIFIED"),verified.copy(target="Another group")))
        assertFalse(OwnerGroupPromotions.canRecheck(group,row("VERIFIED"),verified.copy(state=SideEffectState.UNCERTAIN)))
        assertFalse(OwnerGroupPromotions.canRecheck(group,row("UNCERTAIN"),verified))
        assertFalse(OwnerGroupPromotions.canRecheck(group,row("VERIFIED"),verified.copy(capability="other")))
    }

}
