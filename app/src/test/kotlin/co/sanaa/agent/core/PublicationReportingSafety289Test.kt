package co.sanaa.agent.core

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseLockedException
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import org.json.JSONObject
import java.io.File
import co.sanaa.agent.core.work.*

@Config(sdk=[34])
@RunWith(RobolectricTestRunner::class)
class PublicationReportingSafety289Test {
 private val context get()=ApplicationProvider.getApplicationContext<Context>()
 @Before fun reset() {
   context.getSharedPreferences("publication_reporting_control",0).edit().clear().commit()
   context.getSharedPreferences("manager_digest",0).edit().clear().commit()
   context.getSharedPreferences("manager_report_outbox",0).edit().clear().commit()
   PublicationReportingLocks.reset()
 }
 private fun snapshot(dir:File):Map<String,String> = dir.walkTopDown().associate {it.relativeTo(dir).path to if(it.isDirectory)"DIRECTORY" else java.security.MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") {b->"%02x".format(b)}}
 @Test fun defaultPreservesEnabledContinuityAndDoesNotPersist() {
   val prefs=context.getSharedPreferences("publication_reporting_control",0)
   assertTrue(PublicationReportingControl(context).enabled());assertTrue(prefs.all.isEmpty())
   PublicationReportingControl(context).setEnabled(false)
   assertFalse(PublicationReportingControl(context).enabled())
 }
 @Test fun disabledDoesNotConstructHelpersOrCreateReadWriteDatabases() {
   PublicationReportingControl(context).setEnabled(false)
   context.deleteDatabase("publication_reporting.db");context.deleteDatabase("amara_memory.db")
   var constructed=0
   PublicationReportingControl(context).ifEnabled {constructed++;PublicationEvidenceView(context).use {it.writableDatabase}}
   val before=snapshot(File(context.applicationInfo.dataDir))
   assertEquals(mapOf("available" to false),PublicationReportRead.read(context))
   assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
   assertEquals(0,constructed);assertFalse(context.getDatabasePath("publication_reporting.db").exists());assertFalse(context.getDatabasePath("amara_memory.db").exists())
 }
 @Test fun readOnlyDiagnosticReturnsFourCountsAndChangesNoFilesOrRows() {
   context.deleteDatabase("amara_memory.db");context.deleteDatabase("publication_reporting.db")
   val tx=SideEffectTransaction("synthetic-key",CapabilityIds.POST_TIKTOK,"@fixture","hash",null,SideEffectState.VERIFIED,1,2,"verified fixture")
   AmaraMemory(context).use {assertTrue(it.upsertSideEffectTransaction(tx))}
   PublicationEvidenceView(context).use {it.initialize(listOf(tx),3)}
   val before=snapshot(File(context.applicationInfo.dataDir))
   assertEquals(mapOf("verifiedAtSend" to 1,"verifiedByReconciliation" to 0,"unconfirmed" to 0,"failedAsRecorded" to 0),PublicationReportRead.read(context))
   assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
   AmaraMemory(context).use {assertEquals(tx,it.allSideEffectTransactions().single())}
 }
 @Test fun diagnosticUnavailableOnMissingOrCorruptStateNeverZero() {
   context.deleteDatabase("amara_memory.db");context.deleteDatabase("publication_reporting.db")
   assertEquals(mapOf("available" to false),PublicationReportRead.read(context))
   val f=context.getDatabasePath("publication_reporting.db");f.parentFile!!.mkdirs();f.writeText("not sqlite")
   AmaraMemory(context).use {it.writableDatabase}
   val before=snapshot(File(context.applicationInfo.dataDir))
   assertEquals(mapOf("available" to false),PublicationReportRead.read(context))
   assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
 }
 @Test fun disabledCaptureDoesNotConstructDirectoryOrPruneExistingEvidence() {
   val dir=File(context.filesDir,"youtube-verification-failures");dir.deleteRecursively();dir.mkdirs();File(dir,"old.json").writeText("fixture");File(dir,"old.json").setLastModified(1)
   val before=snapshot(dir);PublicationReportingControl(context).setEnabled(false)
   YouTubeFailureCapture(context).prune(10L*86_400_000)
   assertFalse(YouTubeFailureCapture(context).capture("key","fixture",null));assertEquals(before,snapshot(dir))
 }
 @Test fun reenableRetainsCutoverProofsAlertsAndNeverRecutsHistory() {
   context.deleteDatabase("publication_reporting.db")
   val tx=SideEffectTransaction("uncertain",CapabilityIds.POST_TIKTOK,"@fixture","hash",null,SideEffectState.UNCERTAIN,1,2,"unknown")
   PublicationEvidenceView(context).use {it.initialize(listOf(tx),3);val alerts=it.refresh(listOf(tx),emptyMap(),emptyMap(),4);it.requestAccepted(alerts.single().key,4)}
   val file=context.getDatabasePath("publication_reporting.db");val before=file.readBytes()
   PublicationReportingControl(context).setEnabled(false);assertNull(PublicationReportingControl(context).ifEnabled {error("must not execute")})
   assertArrayEquals(before,file.readBytes());PublicationReportingControl(context).setEnabled(true)
   PublicationEvidenceView(context).use {it.initialize(emptyList(),999);assertEquals(3L,it.report(listOf(tx))["cutover"]);assertEquals(1,it.report(listOf(tx))["historicalUnconfirmed"]);assertEquals(0,it.refresh(listOf(tx),emptyMap(),emptyMap(),1000).size)}
 }
 @Test fun queuedReportingHeldWhileUnrelatedOutboxMessageStillAdmitted() {
   val a=ManagerReportWork.from("synthetic-owner","publication-history-v1","synthetic reporting")!!
   val b=ManagerReportWork.from("synthetic-owner","unrelated-health","synthetic health")!!
   val outbox=ManagerReportOutbox(context)
   outbox.enqueue(a) {WorkQueue.OfferResult.REJECTED_CAP};outbox.enqueue(b) {WorkQueue.OfferResult.REJECTED_CAP}
   PublicationReportingControl(context).setEnabled(false);val admitted=mutableListOf<String>()
   assertEquals(1,outbox.flush {admitted.add(it.dedupeKey);WorkQueue.OfferResult.ACCEPTED})
   assertEquals(listOf(b.dedupeKey),admitted);assertEquals(1,outbox.pendingCount())
   PublicationReportingControl(context).setEnabled(true);assertEquals(1,outbox.flush {WorkQueue.OfferResult.ACCEPTED});assertEquals(0,outbox.pendingCount())
 }
 @Test fun legacyMixedDigestHeldBySavedSourceAndNewDigestsExcludeOnlyReporting() {
   val digest=ManagerDigest(context);val now=java.time.Instant.parse("2026-10-20T12:00:00Z").toEpochMilli()
   digest.retain("publication-history-v1","fixture-shop","owner","reporting",now)
   digest.retain("health","fixture-shop","owner","health",now)
   val rows=digest.due("fixture-shop","owner","daily",0,1,java.time.ZoneOffset.UTC,now)!!.second
   val payload=JSONObject().put("manager_report",true).put("digest_rows",org.json.JSONArray(rows))
   PublicationReportingControl(context).setEnabled(false)
   assertTrue(PublicationReportingControl(context).holds(payload))
   assertFalse(PublicationReportingControl(context).holds(JSONObject().put("manager_report",true).put("report_source","health")))
   assertEquals(1,digest.due("fixture-shop","owner","daily",0,1,java.time.ZoneOffset.UTC,now)!!.second.size)
   PublicationReportingControl(context).setEnabled(true);assertFalse(PublicationReportingControl(context).holds(payload))
 }
 @Test fun lockObservationRecordsCallerStackAndNextOutcomeWithoutRetry() {
   val events=mutableListOf<PublicationReportingLocks.Event>();val old=PublicationReportingLocks.sink;PublicationReportingLocks.sink={events.add(it)}
   try {
    var calls=0
    try {PublicationReportingLocks.observe("fixture-refresh") {calls++;throw SQLiteDatabaseLockedException("private text must not be logged")}}catch(_:SQLiteDatabaseLockedException){}
    assertEquals(1,calls);assertEquals("fixture-refresh",events.single().component);assertEquals("locked",events.single().outcome);assertTrue(events.single().stack.isNotEmpty());assertFalse(events.toString().contains("private text"))
    PublicationReportingLocks.observe("fixture-refresh") {calls++};assertEquals("next-cycle-recovered:fixture-refresh",events.last().outcome)
    try {PublicationReportingLocks.observe("fixture-refresh") {throw SQLiteDatabaseLockedException()}}catch(_:SQLiteDatabaseLockedException){}
    try {PublicationReportingLocks.observe("fixture-refresh") {error("failure")}}catch(_:IllegalStateException){}
    assertEquals("next-cycle-not-recovered:fixture-refresh",events.last().outcome)
   }finally {PublicationReportingLocks.sink=old;PublicationReportingLocks.reset()}
 }
 @Test fun finalizedTargetRetainsIdentityWhileEvidenceStillScrubbedAndRunLogsOnlyCounts() {
   SQLiteDatabase.create(null).use {db ->
    db.execSQL("CREATE TABLE side_effect_transactions(idempotency_key TEXT,capability TEXT,target TEXT,state TEXT,evidence TEXT)")
    val target="+123456789012";db.execSQL("INSERT INTO side_effect_transactions VALUES('fixture','reply_whatsapp',?,'VERIFIED','PIN 1234')",arrayOf(target))
    assertEquals(1,SecretScrubber.scrub(db))
    db.rawQuery("SELECT target,evidence,state FROM side_effect_transactions",null).use {c->assertTrue(c.moveToFirst());assertEquals(target,c.getString(0));assertFalse(c.getString(1).contains("1234"));assertEquals("VERIFIED",c.getString(2))}
    val log=ShadowLog.getLogsForTag("SecretScrubber").last().msg
    assertTrue(log.contains("changed_rows=1"));assertTrue(log.contains("side_effect_transactions.evidence"));assertFalse(log.contains(target));assertFalse(log.contains("1234"))
   }
 }
 @Test fun rowCountTelemetryFailureCannotDisableExistingConfiguredSecretScrubbing() {
   val codec=object:SecretCodec {
    override fun encrypt(alias:String,plaintext:CharArray)=plaintext.concatToString() to "synthetic-iv"
    override fun decrypt(alias:String,blob:String,iv:String)=blob.toCharArray()
    override fun deleteAlias(alias:String)=Unit
   }
   val vault=CredentialVault(context,codec)
   assertEquals(CredentialResult.Stored,vault.store("fixture-slot","fixture.package","fixture","fixture-secret-alpha".toCharArray()))
   SQLiteDatabase.create(null).use {db ->
    db.execSQL("CREATE TABLE future_secret(id TEXT PRIMARY KEY,payload TEXT) WITHOUT ROWID")
    db.execSQL("INSERT INTO future_secret VALUES('fixture-row','prefix fixture-secret-alpha suffix')")
    assertEquals(1,SecretScrubber.scrub(db,vault))
    db.rawQuery("SELECT payload FROM future_secret",null).use {c->c.moveToFirst();assertFalse(c.getString(0).contains("fixture-secret-alpha"));assertTrue(c.getString(0).contains("CREDENTIAL"))}
    val log=ShadowLog.getLogsForTag("SecretScrubber").last().msg
    assertTrue(log.contains("row_count_complete=false"));assertTrue(log.contains("future_secret.payload"));assertFalse(log.contains("fixture-secret-alpha"))
   }
 }
 @Test fun disabledNewReportCannotWriteDigestOrOutboxOrOfferWork() {
   PublicationReportingControl(context).setEnabled(false)
   val digest=ManagerDigest(context);val outbox=ManagerReportOutbox(context)
   val before=snapshot(File(context.applicationInfo.dataDir));var offers=0
   assertFalse(digest.retain("publication-history-v1","fixture-shop","owner","fixture"))
   val item=ManagerReportWork.from("owner","publication-history-v1","fixture")!!
   assertFalse(outbox.enqueue(item) {offers++;WorkQueue.OfferResult.ACCEPTED})
   assertEquals(0,offers);assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
 }
 @Test fun directReportingExecutionWhileDisabledCannotInitializeRuntimeOrOpenLedger() = kotlinx.coroutines.runBlocking {
   PublicationReportingControl(context).setEnabled(false)
   context.deleteDatabase("amara_memory.db")
   val memory=AmaraMemory(context)
   try {
    val executor=WorkExecutor(context,SideEffectRunner(SideEffectLedger.from(memory)),co.sanaa.agent.actions.AccessibilityActions(context))
    val item=ManagerReportWork.from("synthetic-owner","publication-history-v1","fixture")!!
    val result=executor.execute(item)
    assertEquals(co.sanaa.agent.core.work.WorkStatus.SKIPPED,result.status);assertFalse(context.getDatabasePath("amara_memory.db").exists())
   }finally {memory.close()}
 }
 @Test fun scrubRunFailureStillLogsCountsAndColumnsWithoutExceptionValues() {
   val db=SQLiteDatabase.create(null);db.close()
   assertNotNull(runCatching {SecretScrubber.scrub(db)}.exceptionOrNull())
   val log=ShadowLog.getLogsForTag("SecretScrubber").last().msg
   assertTrue(log.contains("completed=false"));assertTrue(log.contains("changed_rows=0"));assertTrue(log.contains("columns="))
 }
 @Test fun unrelatedReportSourceIsNotNewlyPersistedAndDisabledCaptureSettingWritesNothing() {
   val work=ManagerReportWork.from("synthetic-owner","customer:private-fixture","fixture")!!
   assertFalse(work.payload.toString().contains("private-fixture"))
   PublicationReportingControl(context).setEnabled(false)
   val before=snapshot(File(context.applicationInfo.dataDir))
   YouTubeFailureCapture(context).setEnabled(true)
   assertFalse(YouTubeFailureCapture(context).enabled());assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
 }
 @Test fun settingsReadRetainsHistoricalBreakdownWhileDiagnosticReturnsOnlyFourCounts() {
   context.deleteDatabase("amara_memory.db");context.deleteDatabase("publication_reporting.db")
   AmaraMemory(context).use {it.writableDatabase}
   PublicationEvidenceView(context).use {it.initialize(emptyList(),1)}
   assertEquals(0,PublicationReportRead.read(context,countsOnly=false)["historicalUnconfirmed"])
   assertEquals(4,PublicationReportRead.read(context).size)
 }
 @Test fun flagReadSeesCommittedDiskChangesAndMalformedFlagFailsClosed() {
   val control=PublicationReportingControl(context);control.setEnabled(false)
   val file=File(context.applicationInfo.dataDir,"shared_prefs/publication_reporting_control.xml")
   assertFalse(control.enabled())
   file.writeText("<?xml version=\"1.0\" encoding=\"utf-8\"?><map><boolean name=\"publication_reporting_enabled\" value=\"true\" /></map>")
   assertTrue(control.enabled());file.writeText("broken flag");assertFalse(control.enabled())
 }
 @Test fun enabledMissingDatabasesReturnUnavailableWithoutCreatingAnything() {
   context.deleteDatabase("amara_memory.db");context.deleteDatabase("publication_reporting.db")
   val before=snapshot(File(context.applicationInfo.dataDir))
   assertEquals(mapOf("available" to false),PublicationReportRead.read(context));assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
 }
 @Test fun diagnosticRefusesWalWithoutOpeningOrChangingSidecars() {
   context.deleteDatabase("amara_memory.db");context.deleteDatabase("publication_reporting.db")
   AmaraMemory(context).use {it.writableDatabase}
   PublicationEvidenceView(context).use {it.initialize(emptyList(),1)}
   val sidecar=File(context.getDatabasePath("amara_memory.db").path+"-wal");sidecar.writeText("synthetic sidecar")
   val before=snapshot(File(context.applicationInfo.dataDir))
   assertEquals(mapOf("available" to false),PublicationReportRead.read(context));assertEquals(before,snapshot(File(context.applicationInfo.dataDir)))
 }
 @Test fun startupLockNextHealthCycleRecordsRecoveryWithoutRepeatingInitialization() {
   val events=mutableListOf<PublicationReportingLocks.Event>();val old=PublicationReportingLocks.sink;PublicationReportingLocks.sink={events.add(it)}
   try {
    try {PublicationReportingLocks.observe("startup-cutover") {throw SQLiteDatabaseLockedException()}}catch(_:SQLiteDatabaseLockedException){}
    PublicationReportingLocks.observe("health-refresh") {true}
    assertEquals("startup-cutover",events.last().component);assertEquals("next-cycle-recovered:health-refresh",events.last().outcome)
   }finally {PublicationReportingLocks.sink=old;PublicationReportingLocks.reset()}
 }
 @Test fun diagnosticReceiverIsExportedOnlyWithDumpPermission() {
   val info=context.packageManager.getReceiverInfo(android.content.ComponentName(context,co.sanaa.agent.receivers.PublicationReportReceiver::class.java),0)
   assertTrue(info.exported);assertEquals("android.permission.DUMP",info.permission);assertTrue(info.processName.endsWith(":publication_report_read"))
 }
 @Test fun knownRedactedTargetIsNotRepairedAndOtherColumnShapesStillScrubbed() {
   SQLiteDatabase.create(null).use {db ->
    db.execSQL("CREATE TABLE side_effect_transactions(target TEXT,evidence TEXT,state TEXT)")
    db.execSQL("INSERT INTO side_effect_transactions VALUES('[REDACTED:fixture]','OTP 123456','VERIFIED')")
    SecretScrubber.scrub(db)
    db.rawQuery("SELECT target,evidence FROM side_effect_transactions",null).use {c->c.moveToFirst();assertEquals("[REDACTED:fixture]",c.getString(0));assertFalse(c.getString(1).contains("123456"))}
   }
 }
}
