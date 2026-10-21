package co.sanaa.agent.actions

import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.WorkQueue
import java.io.File
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class TikTokProfileMediaRetentionTest {
 @get:Rule val temp=TemporaryFolder()
 private lateinit var memory:AmaraMemory
 private lateinit var queue:WorkQueue
 private lateinit var root:File
 private lateinit var policy:BoundMediaCleanupPolicy
 @Before fun setup() {
  val c=RuntimeEnvironment.getApplication()
  memory=AmaraMemory(c);queue=WorkQueue(c);root=temp.newFolder()
  policy=BoundMediaCleanupPolicy(root,memory,queue)
 }
 @After fun close(){queue.close();memory.close()}
 private fun media(key:String,state:SideEffectState=SideEffectState.VERIFIED,profile:String="@actual.owner",
     boundProfile:String=profile,status:String="COMPLETED",story:Boolean=false):File {
  val bytes=key.toByteArray();val caption="Synthetic caption "+key
  val payload=JSONObject().put("caption",caption).put("posting_account",boundProfile).toString()
  queue.writableDatabase.execSQL("INSERT INTO work_items (dedupe_key,domain,kind,payload,base_value_kes,urgency_half_life_hours,estimated_screen_seconds,created_at,status) VALUES (?, 'TIKTOK', ?, ?, 1, 1, 1, 1, ?)",
   arrayOf(key,if(story)"TIKTOK_STORY_PUBLISH" else "TIKTOK_POST_PUBLISH",payload,status))
  assertTrue(memory.upsertSideEffectTransaction(SideEffectTransaction(key,
   if(story)CapabilityIds.POST_TIKTOK_STORY else CapabilityIds.POST_TIKTOK,profile,
   ContentHashing.hash("$caption\nmedia-sha256:${BoundTikTokMedia.sha256(bytes)}"),
   null,state,1L,1L,"synthetic")))
  return BoundTikTokMedia.prepare(File(root,"tiktok-bound-video"),key,extension="mp4"){bytes}.also {
   it.setLastModified(System.currentTimeMillis()-172_800_000L)
  }
 }
 @Test fun completedProfileBoundMediaKeepsExistingCleanupWithoutDeletingItsReceipt() {
  val f=media("completed-profile")
  assertEquals(1,policy.reclaimOldVerified()["removedCount"])
  assertFalse(f.exists())
  assertEquals(SideEffectState.VERIFIED,memory.findSideEffectTransaction("completed-profile")!!.state)
  assertEquals("@actual.owner",memory.findSideEffectTransaction("completed-profile")!!.target)
 }
 @Test fun uncertainWrongProfileAndActiveReferencesStillPreventCleanup() {
  val uncertain=media("unknown-profile",SideEffectState.UNCERTAIN)
  val wrong=media("wrong-profile",boundProfile="@different.owner")
  val pending=media("pending-profile",status="PENDING")
  assertEquals(0,policy.reclaimOldVerified()["removedCount"])
  assertTrue(uncertain.exists());assertTrue(wrong.exists());assertTrue(pending.exists())
  assertEquals(SideEffectState.UNCERTAIN,memory.findSideEffectTransaction("unknown-profile")!!.state)
 }
 @Test fun prunedQueueStillKeepsPermanentProfileReceiptWhileReclaimingOnlyOldVerifiedMedia() {
  val f=media("archived-profile")
  queue.writableDatabase.execSQL("DELETE FROM work_items")
  assertEquals(1,policy.reclaimOldVerified()["removedCount"])
  assertFalse(f.exists());assertNotNull(memory.findSideEffectTransaction("archived-profile"))
 }
 @Test fun storyReceiptUsesOriginalBoundProfileForExistingRetentionPolicy() {
  val f=media("profile-story",story=true)
  assertEquals(1,policy.reclaimOldVerified()["removedCount"])
  assertFalse(f.exists())
  assertEquals("@actual.owner",memory.findSideEffectTransaction("profile-story")!!.target)
 }
}
