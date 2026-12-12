package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class WhatsAppGroupSettingsTest {
    @Test fun groupStatusCadenceSurvivesReloadWithoutMovingChatOrPermissions() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        val entry=directory.upsert(DirectoryEntry("status-test","Studio group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            mapOf(Operation.SEND to Permission.ALLOW),null,null))
        val settings=WhatsAppGroupSettings(context)
        settings.update(directory,entry.id,"intervalMinutes",60)
        settings.outcome(entry,"DONE","","receipt","VERIFIED")
        val chatDue=settings.row(entry)["nextPromotionAt"]
        assertEquals(180,settings.statusInterval(entry))
        for (m in listOf(120,180,300,0)) {
            settings.update(directory,entry.id,"groupStatusMinutes",m)
            assertEquals(m,WhatsAppGroupSettings(context).statusInterval(entry))
            assertEquals(60,settings.interval(entry))
            assertEquals(chatDue,settings.row(entry)["nextPromotionAt"])
            assertTrue(directory.byId(entry.id)!!.canSend)
        }
        assertTrue(runCatching { settings.update(directory,entry.id,"groupStatusMinutes",1) }.isFailure)
        assertEquals(0,settings.statusInterval(entry))
    }

    @Test fun olderDeliveryHoldSurvivesIdentityChecksAndReloadWithoutChangingTheAttempt() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        for(legacy in listOf(false,true)) {
            val entry=directory.upsert(DirectoryEntry("old-review-$legacy","Older review $legacy",null,emptySet(),true,
                EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
                mapOf(Operation.SEND to Permission.ALLOW),null,null))
            val settings=WhatsAppGroupSettings(context)
            settings.outcome(entry,"DONE","","original-verified","VERIFIED")
            if(legacy) {
                val prefs=context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE)
                val data=org.json.JSONObject(prefs.getString(entry.id,"{}")!!).put("paused",true)
                    .put("lastCheckPassed",false).put("lastCheck",GroupPromotionReadiness.PRIOR_DISPATCH_REVIEW)
                prefs.edit().putString(entry.id,data.toString()).commit()
            } else settings.retainUnresolvedHold(entry)
            settings.recordCheck(entry,true,"Matching conversation opened; no message sent. Posting permission still requires its own check.")
            val restored=WhatsAppGroupSettings(context).row(entry)
            assertEquals(true,restored["priorDeliveryHold"])
            assertEquals("DELIVERY_REVIEW",GroupPromotionReadiness.describe(restored,1,true)["promotionState"])
            assertEquals("original-verified",restored["lastWorkKey"])
            assertEquals("VERIFIED",restored["lastDispatchState"])
            assertEquals(true,restored["lastCheckPassed"])
            assertTrue(directory.byId(entry.id)!!.canSend)
            settings.update(directory,entry.id,"name","Corrected older review $legacy")
            assertEquals(true,settings.row(directory.byId(entry.id)!!)["priorDeliveryHold"])
            settings.update(directory,entry.id,"resume",true)
            assertEquals(false,settings.row(directory.byId(entry.id)!!)["priorDeliveryHold"])
            assertEquals("original-verified",settings.row(entry)["lastWorkKey"])
        }
    }

    @Test fun legacySelfAndStatusEntriesAreNotReportedAsPromotionGroups() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val settings=WhatsAppGroupSettings(context)
        for(name in listOf("You","You (You)","Message yourself","My status","My statuses")) {
            val entry=DirectoryEntry("reserved-$name",name,null,emptySet(),true,
                EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
                mapOf(Operation.SEND to Permission.ALLOW),null,null)
            val row=settings.row(entry)
            assertEquals(true,row["unsupportedDestination"])
            assertEquals(false,row["promote"])
            assertEquals(false,row["promotionsReady"])
            assertTrue(entry.canSend) // Raw historical grants are not rewritten.
        }
    }
    @Test fun thirtyMinuteOwnerIntervalSurvivesReloadAndVerifiedDelivery() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        val entry=directory.upsert(DirectoryEntry("half-hour-group","Half hour group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            mapOf(Operation.SEND to Permission.ALLOW),null,null))
        val settings=WhatsAppGroupSettings(context){100_000L}
        settings.update(directory,entry.id,"intervalMinutes",30)
        settings.outcome(entry,"DONE","","new-send","VERIFIED")
        val restored=WhatsAppGroupSettings(context){100_000L}
        assertEquals(30,restored.interval(entry))
        assertEquals(100_000L+30*60_000L,restored.due(entry))
    }
    @Test fun provenNoTriggerGroupFailureGetsOneNormalCadenceThenHolds() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val entry=DirectoryEntry("pre-send-group-failure","Permitted group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null)
        val settings=WhatsAppGroupSettings(context)
        val reason="Group publication: Failed(reason=external trigger was never dispatched.)"
        settings.outcome(entry,"FAILED",reason,"first","FAILED")
        assertEquals(false,settings.row(entry)["paused"])
        assertEquals("FAILED",settings.row(entry)["lastDispatchState"])
        settings.outcome(entry,"FAILED","Group publication: recipient_composer_unverified","second","FAILED")
        assertEquals(true,settings.row(entry)["paused"])
    }

    @Test fun dispatchEvidenceSurvivesSettingsReloadAndUnknownOutcomeReplacesIt() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val entry=DirectoryEntry("recovery-proof","Recovery group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null)
        val settings=WhatsAppGroupSettings(context)
        settings.outcome(entry,"FAILED","Network failure","attempt-one","NOT_STARTED")
        val restored=WhatsAppGroupSettings(context).row(entry)
        assertEquals("attempt-one",restored["lastWorkKey"])
        assertEquals("NOT_STARTED",restored["lastDispatchState"])
        settings.outcome(entry,"FAILED","Uncertain")
        assertEquals("UNKNOWN",settings.row(entry)["lastDispatchState"])
    }

    @Test fun provenPreSendNetworkFailuresRetryButNeverClearAnExistingHold() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        val entry=directory.upsert(DirectoryEntry("network-test","Network group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null))
        val settings=WhatsAppGroupSettings(context)
        val reason="Pre-send catalogue network failure; no send attempted"
        repeat(3) { settings.outcome(entry,"FAILED",reason) }
        assertEquals(false,settings.row(entry)["paused"])
        assertEquals(0,settings.row(entry)["consecutiveFailures"])
        settings.outcome(entry,"FAILED","Uncertain delivery")
        settings.outcome(entry,"FAILED",reason)
        assertEquals(true,settings.row(entry)["paused"])
    }

    @Test fun missingTerminalSessionHoldsOnlyAffectedGroupForRecoveryWindow() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val settings=WhatsAppGroupSettings(context)
        fun entry(id:String)=DirectoryEntry(id,"Group $id",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null)
        val held=entry("terminal-hold-a")
        val other=entry("terminal-hold-b")
        settings.outcome(held,"FAILED",
            "Terminal shop verification unavailable after bounded recovery; no group send attempted",
            "attempt-a","NOT_STARTED")
        assertEquals(true,settings.row(held)["paused"])
        assertEquals("NOT_STARTED",settings.row(held)["lastDispatchState"])
        assertTrue(settings.due(held) in (System.currentTimeMillis()+29*60_000L)..(System.currentTimeMillis()+31*60_000L))
        assertEquals(false,settings.row(other)["paused"])
        assertEquals(0L,settings.due(other))
    }

    @Test fun profilesFilterWholeTopicsWithoutSharingNamesOrGrantingPermission() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        val settings=WhatsAppGroupSettings(context)
        fun entry(id:String)=directory.upsert(DirectoryEntry(id,"Same",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null))
        val a=entry("profile-a"); val b=entry("profile-b")
        settings.update(directory,a.id,"replyKeywords","printing, design")
        settings.update(directory,a.id,"purpose","Local businesses")
        assertTrue(settings.acceptsReply(a,"Who does printing?"))
        assertFalse(settings.acceptsReply(a,"Redesigning the road today"))
        assertTrue(settings.acceptsReply(b,"General chatter"))
        assertFalse(settings.allows(directory.byId(a.id)!!,"reply"))
        assertTrue(WhatsAppGroupSettings(context).context(a.id).contains("Local businesses"))
        assertFalse(settings.context(b.id).contains("Local businesses"))
    }

    @Test fun duplicateGroupSettingsAreIndependentAndCadencePersists() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val directory=ContactDirectory(ContactDirectoryStore(context))
        val settings=WhatsAppGroupSettings(context)
        fun entry(id:String)=directory.upsert(DirectoryEntry(id,"Same group",null,emptySet(),true,
            EntrySource.WHATSAPP,1L,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null))
        val a=entry("wa-origin:group-a");val b=entry("wa-origin:group-b")
        assertFalse(settings.allows(a,"reply"))
        settings.update(directory,a.id,"listen",true)
        settings.update(directory,a.id,"reply",true)
        settings.update(directory,a.id,"intervalMinutes",60)
        assertTrue(settings.allows(directory.byId(a.id)!!,"reply"))
        assertFalse(settings.allows(directory.byId(b.id)!!,"reply"))
        settings.outcome(directory.byId(a.id)!!,"VERIFIED")
        assertTrue(WhatsAppGroupSettings(context).due(directory.byId(a.id)!!)>System.currentTimeMillis())
        settings.outcome(directory.byId(a.id)!!,"FAILED","Group publication: recipient_unavailable")
        assertTrue(settings.row(directory.byId(a.id)!!)["paused"]==true)
        assertTrue(settings.due(directory.byId(a.id)!!) in (System.currentTimeMillis()+29*60_000L)..(System.currentTimeMillis()+31*60_000L))
        assertTrue((settings.row(directory.byId(a.id)!!)["lastReason"] as String).contains("no matching recipient"))
        settings.update(directory,a.id,"promote",true)
        settings.update(directory,a.id,"resume",true)
        assertTrue(settings.due(directory.byId(a.id)!!)<=System.currentTimeMillis())
        settings.outcome(directory.byId(a.id)!!,"FAILED","Temporary preparation failure")
        assertNotEquals(Long.MAX_VALUE,settings.due(directory.byId(a.id)!!))
        settings.outcome(directory.byId(a.id)!!,"FAILED","Temporary preparation failure")
        assertTrue(settings.row(directory.byId(a.id)!!)["paused"]==true)
        assertTrue(settings.due(directory.byId(a.id)!!) in (System.currentTimeMillis()+29*60_000L)..(System.currentTimeMillis()+31*60_000L))
        settings.outcome(directory.byId(a.id)!!,"DONE")
        assertEquals(0,settings.row(directory.byId(a.id)!!)["consecutiveFailures"])
        settings.update(directory,a.id,"listen",false)
        assertFalse(settings.allows(directory.byId(a.id)!!,"reply"))
        settings.update(directory,a.id,"promote",true)
        assertTrue(settings.allows(directory.byId(a.id)!!,"listen"))
        assertFalse(settings.allows(directory.byId(a.id)!!,"reply"))
    }
    @Test fun verifiedRecoveryPreservesReceiptAndTwoHourSpacingWithoutCatchupBurst() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = ContactDirectory(ContactDirectoryStore(context))
        val entry = directory.upsert(DirectoryEntry("verified-future", "Future group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN, CommercialConsent.UNKNOWN,
            mapOf(Operation.MONITOR to Permission.ALLOW, Operation.SEND to Permission.ALLOW), null, null))
        var clock = 100_000L
        val settings = WhatsAppGroupSettings(context) { clock }
        settings.update(directory, entry.id, "intervalMinutes", 120)
        settings.outcome(entry, "DONE", "", "delivered-occurrence", "VERIFIED")
        settings.retainUnresolvedHold(entry)
        clock += 60 * 60_000L
        assertFalse(settings.resumeVerifiedSchedule(entry, "different-occurrence"))
        assertEquals(true, settings.row(entry)["paused"])
        assertTrue(settings.resumeVerifiedSchedule(entry, "delivered-occurrence"))
        assertEquals(false,settings.row(entry)["priorDeliveryHold"])
        assertEquals(100_000L + 120 * 60_000L, settings.due(entry))
        assertEquals("delivered-occurrence", settings.row(entry)["lastWorkKey"])
        assertEquals("VERIFIED", settings.row(entry)["lastDispatchState"])
        settings.retainUnresolvedHold(entry)
        clock += 12 * 60 * 60_000L
        assertTrue(settings.resumeVerifiedSchedule(entry, "delivered-occurrence"))
        assertEquals(clock, settings.due(entry))
        assertEquals(120, settings.interval(entry))
        settings.outcome(entry, "FAILED", "Uncertain delivery", "unknown-occurrence", "UNCERTAIN")
        assertFalse(settings.resumeVerifiedSchedule(entry, "unknown-occurrence"))
        assertEquals(true, settings.row(entry)["paused"])
    }
}
