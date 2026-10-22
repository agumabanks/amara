package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class OwnerAcknowledgementCoverageTest {
    @Test fun verifiedAcknowledgementStillWaitsForOwnerRatherThanBuyerFollowUp() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("amara_client_coverage.db")
        ClientInquiryCoverage(context).use { s ->
            val key="12:34:synthetic"
            s.observed(key,"12:34","inquiry",1_000,1_000)
            s.answered(key,"I have asked the owner to confirm.",2_000,source="inquiry")
            s.awaitOwner(key,"I have asked the owner to confirm.","inquiry",2_001)
            val row=s.row(key)!!
            assertEquals("OWNER_REVIEW",row.getString("state"))
            assertFalse(s.followUpEligible(row,2_001+4*3_600_000L))
            assertEquals("OWNER_REVIEW",s.due("12:34",2_001+15*60_000L).single().getString("state"))
        }
    }
    @Test fun lateAcknowledgementCannotReplaceANewerBuyerQuestion() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("amara_client_coverage.db")
        ClientInquiryCoverage(context).use { s ->
            val key="12:34:synthetic"
            s.observed(key,"12:34","one",1_000,1_000);s.answered(key,"Acknowledged",2_000,source="one")
            s.observed(key,"12:34","two",3_000,3_000)
            s.awaitOwner(key,"Old acknowledgement","one",4_000)
            assertEquals("NEEDS_REPLY",s.row(key)!!.getString("state"))
            assertEquals("two",s.row(key)!!.getString("source_key"))
        }
    }
    @Test fun explicitOwnerDispositionWinsOverLateAcknowledgement() {
        val context=ApplicationProvider.getApplicationContext<Context>();context.deleteDatabase("amara_client_coverage.db")
        ClientInquiryCoverage(context).use { s ->
            val key="12:34:synthetic"
            s.observed(key,"12:34","one",1_000,1_000);s.answered(key,"Acknowledged",2_000,source="one")
            s.stop(key,"OWNER_HANDLED",3_000);s.awaitOwner(key,"Acknowledged","one",4_000)
            assertEquals("OWNER_HANDLED",s.row(key)!!.getString("state"))
        }
    }
}
