package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.LeadFollowUpPolicy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ClientInquiryCoverageTest {
 private fun store():ClientInquiryCoverage {
  val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase("amara_client_coverage.db");return ClientInquiryCoverage(c)
 }
 @Test fun firstFollowUpIsDueWithinHoursAndNeverLeaksToAnotherShop()=store().use {s->
  s.observed("12:34:wa-origin:client","12:34","event-one",1000,1000)
  assertEquals("NEEDS_REPLY",s.row("12:34:wa-origin:client")!!.getString("state"))
  s.answered("12:34:wa-origin:client","Verified answer",2000)
  assertTrue(s.due("12:34",2000+4*3_600_000L-1).isEmpty())
  assertEquals(1,s.due("12:34",2000+4*3_600_000L).size)
  assertTrue(s.due("99:99",Long.MAX_VALUE).isEmpty())
  assertNull(s.row("legacy unscoped"))
 }
 @Test fun ownerReplyStopsFollowUpsUntilAFreshIncomingArrives()=store().use {s->
  val key="12:34:wa-origin:c";s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",2000)
  s.stop(key,"OWNER_HANDLED",3000);assertTrue(s.due("12:34",Long.MAX_VALUE).isEmpty())
  s.observed(key,"12:34","replayed-one",1000,4000);assertEquals("OWNER_HANDLED",s.row(key)!!.getString("state"))
  s.observed(key,"12:34","fresh-two",5000,5000);assertEquals("NEEDS_REPLY",s.row(key)!!.getString("state"))
 }
 @Test fun fourDayCampaignPersistsAndNeverBurstsAfterOfflineTime()=store().use {s->
  val key="12:34:wa-origin:c"; val start=2000L; val hour=3_600_000L
  s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",start)
  for((count,hours) in listOf(4,24,48,72).withIndex()) {
   assertFalse(s.followUpEligible(s.row(key)!!,start+hours*hour-1))
   assertTrue(s.followUpEligible(s.row(key)!!,start+hours*hour))
   s.followedUp(key,"Follow $count",start+hours*hour,source="one",expectedCount=count)
   assertEquals(count+1,s.row(key)!!.getInt("followups"))
  }
  assertFalse(s.followUpEligible(s.row(key)!!,start+95*hour))
  s.expire("12:34",start+96*hour)
  assertEquals("FOLLOWUP_EXPIRED",s.row(key)!!.getString("state"))
  assertTrue(s.due("12:34",Long.MAX_VALUE).isEmpty())
 }
 @Test fun offlineRecoveryDoesNotSendBacklogInABurst()=store().use {s->
  val key="12:34:wa-origin:c";val h=3_600_000L
  s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",2000)
  s.followedUp(key,"Late first",2000+70*h,source="one",expectedCount=0)
  assertFalse(s.followUpEligible(s.row(key)!!,2000+71*h))
  assertEquals(2000+90*h,s.row(key)!!.getLong("due_at"))
  assertFalse(s.followUpEligible(s.row(key)!!,2000+96*h))
 }
 @Test fun staleReceiptsAndDuplicateReceiptsCannotAdvanceANewLead()=store().use {s->
  val key="12:34:wa-origin:c";val due=2000+4*3_600_000L
  s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",2000,source="one")
  s.followedUp(key,"First",due,source="one",expectedCount=0)
  s.followedUp(key,"Duplicate",due,source="one",expectedCount=0)
  assertEquals(1,s.row(key)!!.getInt("followups"))
  s.observed(key,"12:34","two",due+1,due+1)
  s.answered(key,"Stale answer",due+2,source="one")
  s.followedUp(key,"Stale follow",due+3,source="one",expectedCount=1)
  assertEquals("NEEDS_REPLY",s.row(key)!!.getString("state"))
  assertEquals(0,s.row(key)!!.getInt("followups"))
  assertEquals(due+1+30_000L,s.row(key)!!.getLong("due_at"))
 }
 @Test fun ownerArchiveStopsOldRecoveryButFreshInboundCanReopen()=store().use {s->
  val key="shop:old";s.observed(key,"shop","old-event",100,100)
  s.observed("shop:fresh","shop","new-event",300,300)
  s.observed("shop:updated","shop","updated-event",100,100);s.hold("shop:updated",300)
  assertEquals(listOf(key),s.archiveBefore(200,400))
  assertEquals("OWNER_ARCHIVED",s.row(key)!!.getString("state"))
  assertFalse(s.active("shop",500).any {it.optString("chat_key")==key})
  assertFalse(s.due("shop",Long.MAX_VALUE).any {it.optString("chat_key")==key})
  assertFalse(s.followUpEligible(s.row(key)!!,500))
  s.observed(key,"shop","replayed",100,500)
  assertEquals("OWNER_ARCHIVED",s.row(key)!!.getString("state"))
  assertTrue(s.archiveBefore(200,500).isEmpty())
  assertEquals("NEEDS_REPLY",s.row("shop:fresh")!!.getString("state"))
  assertEquals("OWNER_REVIEW",s.row("shop:updated")!!.getString("state"))
  s.observed(key,"shop","fresh-event",600,600)
  assertEquals("NEEDS_REPLY",s.row(key)!!.getString("state"))
 }
 @Test fun databaseReopenKeepsSchedule() {
  val key="12:34:wa-origin:c"
  store().use {s->s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",2000)}
  ClientInquiryCoverage(ApplicationProvider.getApplicationContext<Context>()).use {s->
   assertEquals(2000+4*3_600_000L,s.row(key)!!.getLong("due_at"))
   assertEquals(2000L,s.row(key)!!.getLong("followup_started_at"))
  }
 }
 @Test fun ownerOrNewIncomingSuppressesThePreparedFollowUp() {
  assertFalse(LeadFollowUpPolicy.ownerOrNewMessage("Our answer",true,"Our answer"))
  assertTrue(LeadFollowUpPolicy.ownerOrNewMessage("Owner has handled this",true,"Our answer"))
  assertTrue(LeadFollowUpPolicy.ownerOrNewMessage("A new inquiry",false,"Our answer"))
  assertTrue(LeadFollowUpPolicy.ownerOrNewMessage("",null,"Our answer"))
 }
 @Test fun ownerHandledRemainsReadOnlyRecoveryCandidateForFourDaysWithoutEnablingFollowUp()=store().use {s->
  val key="12:34:wa-origin:c"
  s.observed(key,"12:34","one",1000,1000);s.answered(key,"Answer",2000)
  s.stop(key,"OWNER_HANDLED",3000)
  assertEquals(1,s.active("12:34",4000).size)
  assertFalse(s.followUpEligible(s.row(key)!!,4000))
  assertTrue(s.due("12:34",4000).isEmpty())
  assertTrue(s.active("other:shop",4000).isEmpty())
  s.checked(key,4000)
  assertEquals(4000L,s.active("12:34",5000).single().getLong("last_checked"))
  assertTrue(s.active("12:34",1001+ClientInquiryCoverage.WINDOW).isEmpty())
 }

}
