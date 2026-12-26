package co.sanaa.agent.modules
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class CustomerFactEventOrderTest {
 private lateinit var context:Context
 private lateinit var codec:TestCustomerFactCodec
 private var now=10000L
 @Before fun reset() { context=ApplicationProvider.getApplicationContext();context.deleteDatabase("amara_conversation_knowledge.db");codec=TestCustomerFactCodec();now=10000 }
 private fun memory()=ConversationKnowledge(context,codec) { now }
 private fun facts(q:String)=JSONArray().put(JSONObject().put("kind","delivery_area").put("evidence",q))
 private fun learn(key:String,time:Long,q:String)=memory().use { it.learn("12:34:customer",q,facts(q),ConversationKnowledge.Source(key,time)) }
 private fun raw()=memory().use { db->db.readableDatabase.rawQuery("SELECT evidence FROM facts",null).use { assertTrue(it.moveToFirst());it.getString(0) } }
 @Test fun oldAfterNewAndReplayCannotOverwriteOrExtendCaptureTime() {
  assertEquals(1,learn("new",5000,"New area").recorded);val original=raw();now=20000
  assertEquals(1,learn("old",4000,"Old area").stale);assertEquals(original,raw())
  assertEquals(1,learn("new",5000,"New area").duplicate);assertEquals(original,raw())
  assertEquals(1,learn("newer",6000,"Current area").recorded)
  assertTrue(memory().use {it.recall("12:34:customer")}.contains("Current area"))
 }
 @Test fun sameKeyChangedTimeBodyAndSameTimeConflictRequireOwnerReview() {
  learn("one",5000,"Current area");val original=raw()
  for(a in listOf(Triple("one",5001L,"Current area"),Triple("one",5000L,"Other area"),Triple("two",5000L,"Other area")))
   assertThrows(ConversationKnowledge.Unavailable::class.java) {learn(a.first,a.second,a.third)}
  memory().use { db->assertThrows(ConversationKnowledge.Unavailable::class.java) {db.learn("12:34:customer","Please use Current area",facts("Current area"),ConversationKnowledge.Source("one",5000))} }
  assertEquals(original,raw())
 }
 @Test fun missingInvalidFutureAndExpiredOriginNeverWrite() {
  memory().use {db->
   for(source in listOf(null,ConversationKnowledge.Source("",1000),ConversationKnowledge.Source("one",10001),ConversationKnowledge.Source("one",0)))
    assertTrue(db.learn("12:34:customer","Current area",facts("Current area"),source).sourceUnavailable)
   now=91L*86400000+10000
   assertTrue(db.learn("12:34:customer","Current area",facts("Current area"),ConversationKnowledge.Source("one",1000)).sourceUnavailable)
   db.readableDatabase.rawQuery("SELECT COUNT(*) FROM facts",null).use {assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0))}
  }
 }
 @Test fun unknownLegacyOrderRequiresReviewUntilExactCurrentReaffirmation() {
  memory().use {it.writableDatabase.execSQL("INSERT INTO facts VALUES('12:34:customer','delivery_area','Legacy area',1000,0)")}
  assertThrows(ConversationKnowledge.Unavailable::class.java) {learn("new",5000,"Other area")}
  assertEquals("Legacy area",raw());assertEquals(1,learn("reaffirm",5000,"Legacy area").recorded)
  assertEquals(1,learn("later",6000,"Other area").recorded)
 }
 @Test fun expiryUsesOriginalTimeNotDelayedProcessingAndKeepsEvidence() {
  val day=86400000L;now=100*day;learn("one",now-89*day,"Current area")
  assertTrue(memory().use {it.recall("12:34:customer")}.contains("Current area"));now+=2*day
  assertEquals("",memory().use {it.recall("12:34:customer")});assertTrue(raw().contains("customer_fact_envelope"))
 }
 @Test fun concurrentEventsAlwaysLeaveNewerStatement() {
  val pool=java.util.concurrent.Executors.newFixedThreadPool(2);val start=java.util.concurrent.CountDownLatch(1)
  try {val jobs=listOf(4000L to "Old area",5000L to "New area").map {(time,q)->pool.submit {start.await();learn("event-$time",time,q)}}
   start.countDown();jobs.forEach {it.get(10,java.util.concurrent.TimeUnit.SECONDS)}
   assertTrue(memory().use {it.recall("12:34:customer")}.contains("New area"))
  } finally {pool.shutdownNow()}
 }
}
