package co.sanaa.agent.core.business

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SalesPilotLedger
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BusinessDraftPracticeTest {
    private lateinit var context:Context
    private val id="00000000-0000-4000-8000-000000000001"
    private var now=1_800_000_000_000L
    private var profile=2
    private fun practice()=BusinessDraftPractice(context,{ if(it==id)profile else null },{now})
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_sales_pilot.db")
        context.getSharedPreferences("pilot_measurement_consent",0).edit().clear().commit()
    }
    @Test fun offByDefaultCreatesNoOpportunityAndDoesNotChangeLegacyConsent() {
        val prefs=context.getSharedPreferences("pilot_measurement_consent",0)
        prefs.edit().putBoolean("enabled",true).putString("scope","319:37").commit()
        assertNull(practice().begin(id,2,UUID.randomUUID().toString()))
        practice().grant(id,2,0,7)
        assertTrue(prefs.getBoolean("enabled",false));assertEquals("319:37",prefs.getString("scope",null))
        SalesPilotLedger(context).use { ledger ->
            assertEquals(0,ledger.draftPracticeSummary(BusinessDraftPractice.scope(id,2),now-1,now+1).getInt("requests"))
        }
    }
    @Test fun expiredBusinessFactsAreReportedAsAReviewBlocker() {
        assertEquals("REVIEWED_FACTS_REQUIRED",BusinessDraftPractice.reason(IllegalStateException("BUSINESS_FACT_EXPIRED")))
    }
    @Test fun consentScopeExpiryClockRollbackAndPendingGrantAreBound() {
        val p=practice();p.grant(id,2,0,1);assertTrue(p.enabled(id,2));assertFalse(p.enabled(id,3))
        p.revoke(id);assertFalse(p.enabled(id,2))
        assertThrows(IllegalStateException::class.java) { p.grant(id,2,1,7) }
        p.grant(id,2,2,1);now--;assertFalse(p.enabled(id,2))
        now+=86_400_001L;assertFalse(p.enabled(id,2))
        for(days in listOf(0,8))assertThrows(IllegalArgumentException::class.java) { p.grant(id,2,3,days) }
    }
    @Test fun sameRequestKeepsOriginalDenominatorAndStoredDraftIsNotDelivery() {
        val p=practice();p.grant(id,2,0,7);val key=UUID.randomUUID().toString()
        val opened=p.begin(id,2,key)!!;now+=100
        assertEquals(opened.opportunity,p.begin(id,2,key)!!.opportunity)
        repeat(3) { p.event(opened,"ATTEMPTED","MODEL_ATTEMPT") }
        p.event(opened,"ADMITTED","DRAFT_STORED",artifact=12)
        p.event(opened,"ADMITTED","UNREVIEWED_DRAFT_READY",artifact=12)
        val report=p.status(id,2).getJSONObject("report")
        assertEquals(1,report.getInt("requests"));assertEquals(1,report.getInt("model_attempted"))
        assertEquals(1,report.getInt("draft_stored"));assertEquals(0,report.getInt("verified_delivery"))
        assertEquals(0,report.getInt("independent_quality_reviews"));assertTrue(report.isNull("production_score"))
        SalesPilotLedger(context).use { ledger ->
            val row=ledger.opportunityById(opened.opportunity)!!
            assertTrue(row.getBoolean("synthetic"));assertEquals(now-100,row.getLong("eligible_at"))
            val real=ledger.report(BusinessDraftPractice.scope(id,2),now-1000,now+1,maturityWindowMs=1)
            assertEquals(0,real.getInt("total"))
        }
    }
    @Test fun blockedRequestsRemainVisibleAndNoRawErrorOrBusinessIdIsStored() {
        val p=practice();p.grant(id,2,0,7);val opened=p.begin(id,2,UUID.randomUUID().toString())!!
        val reason=BusinessDraftPractice.reason(IllegalStateException("PRIVATE CUSTOMER ERROR Jane 0700000000"))
        p.event(opened,"BLOCKED","DRAFT_NOT_RETURNED",reason)
        val report=p.status(id,2).getJSONObject("report")
        assertEquals(1,report.getInt("requests"));assertEquals(1,report.getInt("blocked"));assertEquals(0,report.getInt("pending"))
        SalesPilotLedger(context).use { ledger ->
            val data=ledger.opportunityById(opened.opportunity).toString()+ledger.opportunityEvents(opened.opportunity).toString()
            assertFalse(data.contains("PRIVATE CUSTOMER"));assertFalse(data.contains("Jane"));assertFalse(data.contains(id))
        }
    }
    @Test fun summaryIncludesOnlyEventsAtOrBeforeCutoffAndKeepsPendingRequests() {
        SalesPilotLedger(context).use { ledger ->
            val one=ledger.draftPracticeOpportunity("shop:a","one",1000)
            val two=ledger.draftPracticeOpportunity("shop:a","two",1000)
            val other=ledger.draftPracticeOpportunity("shop:b","other",1000)
            ledger.event(one,"BLOCKED","DRAFT_NOT_RETURNED",5000,reasonCode="AT_CUTOFF")
            ledger.event(two,"BLOCKED","DRAFT_NOT_RETURNED",5001,reasonCode="AFTER_CUTOFF")
            ledger.event(other,"BLOCKED","DRAFT_NOT_RETURNED",4000,reasonCode="OTHER_SHOP")
            val early=ledger.draftPracticeSummary("shop:a",0,5000)
            assertEquals(2,early.getInt("requests"));assertEquals(1,early.getInt("blocked"))
            assertEquals(1,early.getInt("pending"))
            assertEquals(1,early.getJSONObject("blocker_reasons").getInt("AT_CUTOFF"))
            assertFalse(early.getJSONObject("blocker_reasons").has("AFTER_CUTOFF"))
            assertFalse(early.getJSONObject("blocker_reasons").has("OTHER_SHOP"))
            val later=ledger.draftPracticeSummary("shop:a",0,5002)
            assertEquals(2,later.getInt("blocked"));assertEquals(0,later.getInt("pending"))
        }
    }
    @Test fun revokeAndProfileEditStopCollectionWithoutRemovingHistory() {
        val p=practice();p.grant(id,2,0,7);val opened=p.begin(id,2,UUID.randomUUID().toString())!!
        p.revoke(id);p.event(opened,"ADMITTED","DRAFT_STORED",artifact=12)
        assertNull(p.begin(id,2,UUID.randomUUID().toString()))
        p.grant(id,2,2,7)
        p.event(opened,"ADMITTED","DRAFT_STORED",artifact=12)
        assertEquals(0,p.status(id,2).getJSONObject("report").getInt("draft_stored"))
        profile=3;assertFalse(p.enabled(id,2));assertFalse(p.enabled(id,3))
        assertEquals("UNAVAILABLE",p.status(id,2).getString("recording_status"))
        SalesPilotLedger(context).use { assertNotNull(it.opportunityById(opened.opportunity)) }
    }
    @Test fun corruptCollectionGenerationCannotTurnDiagnosticFailureIntoWorkFailure() {
        val p=practice();p.grant(id,2,0,7);val opened=p.begin(id,2,UUID.randomUUID().toString())!!
        context.getSharedPreferences("pilot_measurement_consent",0).edit().putInt("draft_generation:$id",Int.MAX_VALUE).commit()
        p.event(opened,"ATTEMPTED","MODEL_ATTEMPT")
        assertEquals("UNAVAILABLE",p.recordingState(id,2))
    }
    @Test fun practiceCannotWriteVerifiedDeliveryAndOtherBusinessesStayIsolated() {
        val p=practice();p.grant(id,2,0,7);val opened=p.begin(id,2,UUID.randomUUID().toString())!!
        assertThrows(IllegalArgumentException::class.java) { p.event(opened,"VERIFIED","DELIVERED") }
        assertNull(p.begin("00000000-0000-4000-8000-000000000002",2,UUID.randomUUID().toString()))
        assertEquals(0,p.status(id,2).getJSONObject("report").getInt("verified_delivery"))
    }
    @Test fun capacityStopsCollectionWithoutDeletingRowsOrClearingIncompleteMarker() {
        val p=practice();p.grant(id,2,0,7);val first=p.begin(id,2,UUID.randomUUID().toString())!!
        SalesPilotLedger(context).use { ledger ->
            val hashedScope=ledger.opportunityById(first.opportunity)!!.getString("scope_id")
            val db=ledger.writableDatabase;db.beginTransaction()
            try {
                for(i in 1 until 10000)db.execSQL("INSERT INTO opportunities(opportunity_id,scope,work,workflow,eligible_at,created_at,synthetic,cohort) VALUES(?,?,?,?,?,?,?,?)",
                    arrayOf<Any>("synthetic-filler-$i",hashedScope,"synthetic-filler-$i","PUBLIC_MARKETING_DRAFT_PRACTICE",now,now,1,"public_draft_practice_v1"))
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
        }
        assertNull(p.begin(id,2,UUID.randomUUID().toString()))
        assertEquals("UNAVAILABLE",p.recordingState(id,2))
        p.revoke(id);p.grant(id,2,2,7)
        assertEquals("UNAVAILABLE",p.recordingState(id,2))
        assertEquals(10000,p.status(id,2).getJSONObject("report").getInt("requests"))
    }

}
