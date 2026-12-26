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
@Config(sdk = [28])
class WhatsAppGroupSettingsBackoffTest {
    @Test fun pickerCollapseCanScheduleInspectionButCannotReleaseAnUnknownDispatch() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = DirectoryEntry("picker-read", "Test group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        val clock = 1_000_000L
        for (state in listOf("FAILED","UNCERTAIN")) {
            context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
            val settings = WhatsAppGroupSettings(context) { clock }
            settings.outcome(entry,"FAILED","Group publication: picker_search","wa-group-period:1:g",state)
            assertEquals(true,settings.row(entry)["paused"])
            assertEquals(clock + (if (state=="FAILED") 5 else 30) * 60_000L,settings.due(entry))
            assertEquals(state,settings.row(entry)["lastDispatchState"])
        }
    }

    @Test fun onlyScheduledSearchBeforeDispatchGetsOneEarlyReadOnlyCheck() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = DirectoryEntry("early-read", "Test group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        var clock = 1_000_000L
        val reason = "Exact group conversation unavailable before send: search_input: editable search field unavailable; no send attempted"
        for (state in listOf("NOT_STARTED", "UNCERTAIN", "UNKNOWN")) {
            context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
            val settings = WhatsAppGroupSettings(context) { clock }
            settings.outcome(entry, "FAILED", reason, "wa-group-period:123:test", state)
            assertEquals(true,settings.row(entry)["paused"])
            assertEquals(clock + (if (state=="NOT_STARTED") 5 else 30) * 60_000L, settings.due(entry))
            clock = settings.due(entry)
            settings.recoveryChecked(entry)
            assertEquals(clock + 60 * 60_000L,settings.due(entry))
        }
    }

    @Test fun recoveryBackoffPersistsAcrossReloadsCapsAndResetsOnSuccess() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("whatsapp_group_settings", Context.MODE_PRIVATE).edit().clear().commit()
        val entry = DirectoryEntry("backoff", "Test group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        var clock = 1_000_000L
        var settings = WhatsAppGroupSettings(context) { clock }
        settings.outcome(entry, "FAILED", "Uncertain", "original", "UNCERTAIN")
        assertEquals(clock + 30 * 60_000L, settings.due(entry))
        for (minutes in listOf(60, 120, 240, 360, 360)) {
            clock = settings.due(entry)
            settings.recoveryChecked(entry)
            settings = WhatsAppGroupSettings(context) { clock }
            assertEquals(clock + minutes * 60_000L, settings.due(entry))
            assertEquals("original", settings.row(entry)["lastWorkKey"])
            assertEquals("UNCERTAIN", settings.row(entry)["lastDispatchState"])
        }
        settings.outcome(entry, "VERIFIED", workKey = "future", dispatchState = "VERIFIED")
        assertEquals(0, settings.row(entry)["recoveryBackoffIndex"])
        assertEquals(false, settings.row(entry)["paused"])
    }
    @Test fun reconnectRequestsOneReadCheckWithoutClearingHoldOrDispatchEvidence() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
        val entry=DirectoryEntry("held","Approved group",null,emptySet(),true,EntrySource.OWNER_CREATED,1L,
            Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,emptyMap(),null,null)
        var clock=1000000L
        val settings=WhatsAppGroupSettings(context) { clock }
        settings.outcome(entry,"FAILED","recipient_not_loaded","known-attempt","FAILED")
        settings.outcome(entry,"FAILED","recipient_not_loaded","known-attempt","FAILED")
        settings.recoveryChecked(entry)
        assertTrue(settings.due(entry)>clock)
        clock+=1000;settings.requestRecovery(entry)
        val requestedAt = clock
        clock += 1000
        val reopened = WhatsAppGroupSettings(context) { clock }
        reopened.requestRecovery(entry)
        assertEquals(requestedAt, settings.due(entry))
        assertEquals(true,settings.row(entry)["paused"])
        assertEquals("known-attempt",settings.row(entry)["lastWorkKey"])
        assertEquals("FAILED",settings.row(entry)["lastDispatchState"])
        settings.recoveryChecked(entry)
        assertTrue(settings.due(entry)>clock)
        assertEquals(true,settings.row(entry)["paused"])
    }

    @Test fun correctingANameRetainsItsOldIdentityAndUncertainDeliveryHold() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("contact_directory.db")
        context.getSharedPreferences("whatsapp_group_settings",Context.MODE_PRIVATE).edit().clear().commit()
        val store=ContactDirectoryStore(context)
        val directory=ContactDirectory(store)
        val entry=DirectoryEntry("correct-name","UG- DRC DIASPORA ASS…",null,setOf("Earlier name"),true,
            EntrySource.OWNER_CREATED,null,Ambiguity.UNIQUE,Classification.UNKNOWN,CommercialConsent.UNKNOWN,
            mapOf(Operation.SEND to Permission.ALLOW, Operation.MONITOR to Permission.ALLOW),null,null)
        directory.upsert(entry)
        val settings=WhatsAppGroupSettings(context)
        settings.outcome(entry,"FAILED","Uncertain","original-receipt","UNCERTAIN")
        settings.update(directory,entry.id,"name","UG- DRC DIASPORA ASSN. 🇺🇬🇨🇩")
        val corrected=requireNotNull(directory.byId(entry.id))
        assertEquals("UG- DRC DIASPORA ASSN. 🇺🇬🇨🇩",corrected.displayName)
        assertTrue(corrected.aliases.containsAll(setOf(entry.displayName,"Earlier name")))
        assertEquals(entry.permissions[Operation.SEND],corrected.permissions[Operation.SEND])
        assertEquals(true,settings.row(corrected)["paused"])
        assertEquals("original-receipt",settings.row(corrected)["lastWorkKey"])
        assertEquals("UNCERTAIN",settings.row(corrected)["lastDispatchState"])
        store.close()
    }

    @Test fun doctorInspectionDoesNotDelayScheduledReceiptReview() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = DirectoryEntry("doctor-schedule", "Test group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        var clock = 1_000_000L
        val settings = WhatsAppGroupSettings(context) { clock }
        settings.recordCheck(entry, true, "Message box checked by Doctor")
        assertEquals(0L, settings.scheduleReviewAt(entry))

        settings.recoveryChecked(entry)
        val reviewAt = clock + 6 * 3_600_000L
        clock += 3_600_000L
        settings.recordCheck(entry, true, "Message box checked again")
        assertEquals(reviewAt, settings.scheduleReviewAt(entry))
    }

    @Test fun newHoldAfterVerifiedPostDoesNotReuseAnOldRecoveryJob() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = DirectoryEntry("old-request", "Test group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        var clock = 1_000_000L
        val settings = WhatsAppGroupSettings(context) { clock }
        settings.outcome(entry, "FAILED", "Uncertain", "original", "UNCERTAIN")
        clock += 1_000L
        settings.requestRecovery(entry)
        settings.recoveryChecked(entry)

        clock += 1_000L
        settings.outcome(entry, "VERIFIED", workKey = "delivered", dispatchState = "VERIFIED")
        settings.retainUnresolvedHold(entry)
        assertEquals(clock + 30 * 60_000L, settings.due(entry))
        assertEquals("delivered", settings.row(entry)["lastWorkKey"])

        val prefs = context.getSharedPreferences("whatsapp_group_settings", Context.MODE_PRIVATE)
        val legacy = org.json.JSONObject(prefs.getString(entry.id, "{}")!!)
            .put("recoveryRequestedAt", clock - 1_000L)
        prefs.edit().putString(entry.id, legacy.toString()).commit()
        assertEquals(clock + 30 * 60_000L, settings.due(entry))
    }


    @Test fun fourFailuresSurviveRestartAndReconnectUntilEvidenceChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val entry = DirectoryEntry("limit", "Group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        var clock = 1_000_000L
        fun reload() = WhatsAppGroupSettings(context) { clock }
        reload().outcome(entry, "FAILED", "Uncertain", "original", "UNCERTAIN")
        repeat(3) {
            clock = reload().due(entry)
            reload().recoveryChecked(entry)
            assertEquals(it == 2, reload().failedRecovery(entry, "Still unresolved"))
        }
        clock++
        reload().requestRecovery(entry, automatic = true)
        assertEquals(Long.MAX_VALUE, reload().due(entry))
        assertEquals(true, reload().row(entry)["needsRecoveryReview"])
        assertEquals(0L, reload().due(entry.copy(id = "healthy")))
        reload().requestRecovery(entry)
        assertEquals(clock, reload().due(entry))
        assertEquals("original", reload().row(entry)["lastWorkKey"])
        assertTrue(reload().row(entry)["paused"] == true)
        reload().outcome(entry, "VERIFIED", workKey = "fresh", dispatchState = "VERIFIED")
        assertEquals(0, reload().row(entry)["failedRounds"])
    }

    @Test fun networkFailuresCannotScheduleFiveMinuteRetriesForever() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = WhatsAppGroupSettings(context)
        val entry = DirectoryEntry("network-limit", "Group", null, emptySet(), true,
            EntrySource.WHATSAPP, 1L, Ambiguity.UNIQUE, Classification.UNKNOWN,
            CommercialConsent.UNKNOWN, emptyMap(), null, null)
        repeat(4) {
            settings.outcome(entry, "FAILED", "Pre-send catalogue network failure; no send attempted", "slot", "NOT_STARTED")
        }
        assertEquals(Long.MAX_VALUE, settings.due(entry))
        assertEquals(true, settings.row(entry)["needsRecoveryReview"])
    }
}
