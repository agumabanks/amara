package co.sanaa.agent.core.work
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class TikTokActiveProfileStoreTest {
 private val context:Context get()=ApplicationProvider.getApplicationContext()
 private fun store():Pair<WorkQueue,DailyPostingStore> {
  context.deleteDatabase("amara_work_queue.db")
  context.getSharedPreferences("posting_schedule",Context.MODE_PRIVATE).edit().clear().commit()
  val q=WorkQueue(context);return q to DailyPostingStore(context,q)
 }
 @Test fun followingNativeProfileRetainsOldPlanHistoryAndCarriesOwnerLimits() {
  val(q,s)=store();val old=PostingAccount("tiktok","@old.owner","1:2")
  s.setTikTokHandle(old.handle);s.setMode("tiktok","daily")
  val cfg=DailyPostingConfig.defaults("tiktok");s.save(old,cfg)
  val plan=s.ensurePlan(old,java.time.Instant.parse("2026-10-21T00:00:00Z").toEpochMilli())
  val before=q.readableDatabase.rawQuery("SELECT config,account,shop,failures,paused FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use {
   assertTrue(it.moveToFirst());(0..4).map { n->it.getString(n) } }
  assertTrue(s.followObservedTikTokProfile(old.handle,"@new.owner",old.shop))
  assertEquals("@new.owner",s.tikTokHandle())
  assertEquals(cfg,s.config(old.copy(handle="@new.owner")))
  val after=q.readableDatabase.rawQuery("SELECT config,account,shop,failures,paused FROM posting_plans WHERE plan_key=?",arrayOf(plan)).use {
   assertTrue(it.moveToFirst());(0..4).map { n->it.getString(n) } }
  assertEquals(before,after);q.close()
 }
 @Test fun activeBoostKeepsItsAccountWhenTikTokChangesProfile() {
  val (queue, store) = store()
  queue.use {
   val account = PostingAccount("tiktok", "@campaign.owner", "1:2")
   store.setTikTokHandle(account.handle)
   store.save(account, DailyPostingConfig.defaults("tiktok"))
   store.tikTokProfilePinned = { handle, shop -> handle == account.handle && shop == account.shop }
   assertFalse(store.followObservedTikTokProfile(account.handle, "@other.owner", account.shop))
   assertEquals(account.handle, store.tikTokHandle())
   assertNull(store.storedSettingsAccount("tiktok", "@other.owner"))
   assertTrue(store.followObservedTikTokProfile(account.handle, account.handle, account.shop))
   store.tikTokProfilePinned = { _, _ -> false }
   assertTrue(store.followObservedTikTokProfile(account.handle, "@other.owner", account.shop))
   assertEquals("@other.owner", store.tikTokHandle())
  }
 }
 @Test fun returningProfileKeepsItsExistingOwnerLimits() {
  val(q,s)=store();val old=PostingAccount("tiktok","@old.owner","1:2");val other=old.copy(handle="@other.owner")
  val cfg=DailyPostingConfig.defaults("tiktok");s.save(other,cfg.copy(dailyMin=10,dailyMax=20,dailyCeiling=20))
  s.save(old,cfg);s.setTikTokHandle(old.handle)
  assertTrue(s.followObservedTikTokProfile(old.handle,other.handle,old.shop))
  assertEquals(20,s.config(other).dailyCeiling);q.close()
 }
 @Test fun changedSettingsOrShopCannotBeOverwrittenByStaleObservation() {
  val(q,s)=store();val old=PostingAccount("tiktok","@old.owner","1:2")
  s.save(old,DailyPostingConfig.defaults("tiktok"));s.setTikTokHandle(old.handle)
  assertFalse(s.followObservedTikTokProfile(old.handle,"@new.owner","1:3"))
  assertFalse(s.followObservedTikTokProfile("@stale.owner","@new.owner",old.shop))
  assertFalse(s.followObservedTikTokProfile(old.handle,"unreadable name",old.shop))
  assertEquals(old.handle,s.tikTokHandle());q.close()
 }
 @Test fun outcomeReceiptUsesBoundDestinationEvenWhenLatestObservedProfileIsDifferent() {
  val(q,s)=store()
  val job=WorkItem("receipt-job",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
   org.json.JSONObject().put("posting_account","@actual.owner").put("shop_scope","1:2"),
   baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
  s.recordLegacyOutcome(job,WorkStatus.DONE,"@later.observed")
  q.readableDatabase.rawQuery("SELECT detail FROM posting_events WHERE event='posting_outcome'",null).use {
   assertTrue(it.moveToFirst())
   assertEquals("@actual.owner",org.json.JSONObject(it.getString(0)).getString("account"))
  }
  q.close()
 }

}
