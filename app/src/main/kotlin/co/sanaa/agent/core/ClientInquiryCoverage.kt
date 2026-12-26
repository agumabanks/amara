package co.sanaa.agent.core

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import co.sanaa.agent.actions.WhatsAppSessionGuard

/** New verified business conversations only. Historical unscoped chat is never enrolled. */
class ClientInquiryCoverage(private val context:Context):SQLiteOpenHelper(context,"amara_client_coverage.db",null,2),java.io.Closeable {
 // BP-21: measurement is observational. It never grants permission or upgrades an
 // unverified delivery. Failures are contained so reply preparation still proceeds.
 private fun measure(scope:String,source:String,eligibleAt:Long,block:(SalesPilotLedger,String)->Unit) {
  if(scope.isBlank()||source.isBlank()||eligibleAt<=0||!PilotMeasurementPolicy.enabled(context,scope))return
  runCatching {
   SalesPilotLedger(context.applicationContext).use { ledger ->
    val opportunity=ledger.opportunity(scope,source,"WHATSAPP_INQUIRY",eligibleAt,
      cohort="whatsapp_inquiry",contractVersion="wa-inquiry-v1")
    block(ledger,opportunity)
   }
  }
 }
 private fun changed():Boolean=readableDatabase.rawQuery("SELECT changes()",null).use {it.moveToFirst()&&it.getInt(0)>0}
 override fun onCreate(db:SQLiteDatabase) {db.execSQL("CREATE TABLE coverage(chat_key TEXT PRIMARY KEY,scope TEXT NOT NULL,source_key TEXT NOT NULL,state TEXT NOT NULL,last_inbound INTEGER NOT NULL,last_reply TEXT NOT NULL DEFAULT '',due_at INTEGER NOT NULL DEFAULT 0,followups INTEGER NOT NULL DEFAULT 0,last_checked INTEGER NOT NULL DEFAULT 0,updated_at INTEGER NOT NULL,followup_started_at INTEGER NOT NULL DEFAULT 0)")}
 override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int) {
  if(oldVersion<2) {
   db.execSQL("ALTER TABLE coverage ADD COLUMN followup_started_at INTEGER NOT NULL DEFAULT 0")
   // Existing campaigns keep their original inbound clock; upgrades never reset the window.
   db.execSQL("UPDATE coverage SET followup_started_at=last_inbound WHERE state='WAITING_CLIENT'")
  }
 }
 @Synchronized fun observed(chatKey:String,scope:String,source:String,at:Long,now:Long=System.currentTimeMillis()) {
  if(scope.isBlank() || !chatKey.startsWith("$scope:") || source.isBlank())return
  val old=row(chatKey)
  if(old!=null && at<=old.optLong("last_inbound"))return
  writableDatabase.execSQL("INSERT OR REPLACE INTO coverage(chat_key,scope,source_key,state,last_inbound,last_reply,due_at,followups,updated_at) VALUES(?,?,?,'NEEDS_REPLY',?,'',?,0,?)",arrayOf<Any>(chatKey,scope,source,at,now+30_000L,now))
  measure(scope,source,at) { ledger,opportunity ->
   ledger.event(opportunity,"ELIGIBLE","INBOUND_ELIGIBLE",at,certainty="NOT_APPLICABLE")
  }
 }
 @Synchronized fun answered(chatKey:String,reply:String,now:Long=System.currentTimeMillis(),source:String?=null) {
  val lead=row(chatKey)
  val expected=source ?: lead?.optString("source_key") ?: return
  writableDatabase.execSQL("UPDATE coverage SET state='WAITING_CLIENT',last_reply=?,followup_started_at=?,due_at=?,updated_at=? WHERE chat_key=? AND state='NEEDS_REPLY' AND source_key=?",arrayOf<Any>(reply,now,now+4*3_600_000L,now,chatKey,expected))
  if(changed() && lead!=null) measure(lead.optString("scope"),lead.optString("source_key"),lead.optLong("last_inbound")) { ledger,opportunity ->
   ledger.event(opportunity,"VERIFIED","REPLY_VERIFIED",now,certainty="VERIFIED")
  }
 }
 /** A verified acknowledgement is not an owner answer or a completed request. */
 @Synchronized fun awaitOwner(chatKey:String,reply:String,source:String,now:Long=System.currentTimeMillis()) {
  val lead=row(chatKey)
  writableDatabase.execSQL("UPDATE coverage SET state='OWNER_REVIEW',last_reply=?,due_at=?,updated_at=? WHERE chat_key=? AND state IN ('NEEDS_REPLY','WAITING_CLIENT') AND source_key=?",
   arrayOf<Any>(reply,now+15*60_000L,now,chatKey,source))
  if(changed() && lead!=null) measure(lead.optString("scope"),lead.optString("source_key"),lead.optLong("last_inbound")) { ledger,opportunity ->
   ledger.event(opportunity,"HANDOFF_PENDING","OWNER_REVIEW",now,certainty="UNKNOWN")
  }
 }
 /** Explicit owner retirement; keep the original inbound clock to suppress old replay. */
 @Synchronized fun archiveBefore(cutoff:Long,now:Long):List<String> {
  val db=writableDatabase
  db.beginTransaction()
  try {
   val keys=db.rawQuery("SELECT chat_key FROM coverage WHERE last_inbound<? AND updated_at<? AND state IN ('NEEDS_REPLY','WAITING_CLIENT','OWNER_REVIEW')",arrayOf(cutoff.toString(),cutoff.toString())).use {c->buildList {while(c.moveToNext())add(c.getString(0))}}
   db.execSQL("UPDATE coverage SET state='OWNER_ARCHIVED',due_at=0,updated_at=? WHERE last_inbound<? AND updated_at<? AND state IN ('NEEDS_REPLY','WAITING_CLIENT','OWNER_REVIEW')",arrayOf<Any>(now,cutoff,cutoff))
   db.setTransactionSuccessful()
   return keys
  } finally {db.endTransaction()}
 }
 @Synchronized fun stop(chatKey:String,reason:String,now:Long=System.currentTimeMillis()) {
  require(reason in setOf("OWNER_HANDLED","PERSONAL","CLOSED","NO_REPLY_NEEDED"))
  val lead=row(chatKey)
  writableDatabase.execSQL("UPDATE coverage SET state=?,due_at=0,updated_at=? WHERE chat_key=?",arrayOf<Any>(reason,now,chatKey))
  if(changed() && lead!=null) measure(lead.optString("scope"),lead.optString("source_key"),lead.optLong("last_inbound")) { ledger,opportunity ->
   ledger.event(opportunity,"OWNER_HANDLED",reason,now,certainty="NOT_APPLICABLE")
  }
 }
 @Synchronized fun followedUp(chatKey:String,reply:String,now:Long=System.currentTimeMillis(),source:String?=null,expectedCount:Int?=null) {
  val lead=row(chatKey) ?: return
  val count=lead.optInt("followups")
  if(!followUpEligible(lead,now) || (source!=null && source!=lead.optString("source_key")) ||
      (expectedCount!=null && expectedCount!=count))return
  val started=lead.optLong("followup_started_at")
  val next=when(count+1) {1->started+24*3_600_000L;2->started+48*3_600_000L;3->started+72*3_600_000L;else->started+WINDOW}
  // Compare source and count in SQL: a late receipt must not advance a newer lead.
  writableDatabase.execSQL("UPDATE coverage SET followups=followups+1,last_reply=?,due_at=?,updated_at=? WHERE chat_key=? AND state='WAITING_CLIENT' AND source_key=? AND followups=?",arrayOf<Any>(reply,maxOf(next,now+MIN_GAP),now,chatKey,lead.getString("source_key"),count))
  if(changed()) measure(lead.optString("scope"),lead.optString("source_key"),lead.optLong("last_inbound")) { ledger,opportunity ->
   ledger.event(opportunity,"DISPATCHED","FOLLOWUP_VERIFIED",now,certainty="VERIFIED")
  }
 }
 // Filter before the SQL limit. A full page of old leads must not hide a new inquiry.
 internal fun sessionCutoff():Long = if(WhatsAppSessionGuard.held(context)) Long.MAX_VALUE
  else WhatsAppSessionGuard.lastReviewedAt(context)
 fun followUpEligible(lead:JSONObject,now:Long=System.currentTimeMillis()):Boolean =
  WhatsAppSessionGuard.workBlocker(context, lead.optLong("last_inbound"))==null &&
  lead.optString("state")=="WAITING_CLIENT" && lead.optInt("followups")<MAX_FOLLOWUPS &&
   lead.optLong("followup_started_at")>0 && now>=lead.optLong("due_at") &&
   now-lead.optLong("followup_started_at")<WINDOW
 fun expire(scope:String,now:Long=System.currentTimeMillis()) {
  writableDatabase.execSQL("UPDATE coverage SET state='FOLLOWUP_EXPIRED',due_at=0,updated_at=? WHERE scope=? AND state='WAITING_CLIENT' AND followup_started_at>0 AND followup_started_at<=?",arrayOf<Any>(now,scope,now-WINDOW))
 }
 companion object {
  const val WINDOW=4*24*3_600_000L
  const val MAX_FOLLOWUPS=4
  const val MIN_GAP=20*3_600_000L
 }
 @Synchronized fun hold(chatKey:String,now:Long=System.currentTimeMillis()) {
  val lead=row(chatKey)
  writableDatabase.execSQL("UPDATE coverage SET state='OWNER_REVIEW',updated_at=? WHERE chat_key=?",arrayOf<Any>(now,chatKey))
  if(changed() && lead!=null) measure(lead.optString("scope"),lead.optString("source_key"),lead.optLong("last_inbound")) { ledger,opportunity ->
   ledger.event(opportunity,"BLOCKED","OWNER_REVIEW",now,certainty="NOT_APPLICABLE")
  }
 }
 fun row(key:String):JSONObject?=readableDatabase.rawQuery("SELECT * FROM coverage WHERE chat_key=?",arrayOf(key)).use {c->if(!c.moveToFirst())null else JSONObject().apply {c.columnNames.forEachIndexed {i,n->put(n,if(c.getType(i)==android.database.Cursor.FIELD_TYPE_INTEGER)c.getLong(i) else c.getString(i))}}}
 fun checked(key:String,now:Long=System.currentTimeMillis()) {writableDatabase.execSQL("UPDATE coverage SET last_checked=? WHERE chat_key=?",arrayOf<Any>(now,key))}
 fun settled(scope:String):List<String> = readableDatabase.rawQuery("SELECT chat_key FROM coverage WHERE scope=? AND state IN ('OWNER_HANDLED','PERSONAL','CLOSED','NO_REPLY_NEEDED')",arrayOf(scope)).use {c->buildList {while(c.moveToNext())add(c.getString(0))}}
 fun active(scope:String,now:Long=System.currentTimeMillis(),inboundAfter:Long=Long.MIN_VALUE):List<JSONObject> = readableDatabase.rawQuery("SELECT chat_key FROM coverage WHERE scope=? AND last_inbound>? AND (state IN ('WAITING_CLIENT','NEEDS_REPLY','OWNER_REVIEW') OR (state='OWNER_HANDLED' AND last_inbound>=?)) ORDER BY last_checked ASC,updated_at ASC LIMIT 100",arrayOf(scope,inboundAfter.toString(),(now-WINDOW).toString())).use {c->buildList {while(c.moveToNext())row(c.getString(0))?.let(::add)}}
 fun due(scope:String,now:Long=System.currentTimeMillis(),inboundAfter:Long=Long.MIN_VALUE):List<JSONObject> = readableDatabase.rawQuery("SELECT chat_key FROM coverage WHERE scope=? AND last_inbound>? AND state IN ('WAITING_CLIENT','NEEDS_REPLY','OWNER_REVIEW') AND due_at<=? ORDER BY due_at LIMIT 50",arrayOf(scope,inboundAfter.toString(),now.toString())).use {c->buildList {while(c.moveToNext())row(c.getString(0))?.let(::add)}}
}
