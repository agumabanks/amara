package co.sanaa.agent.core

import android.content.Context
import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.security.MessageDigest

/** Reporting only. Never consulted by dispatch, retry, cadence, revenue or unresolved gates. */
class PublicationEvidenceView(private val context: Context) : SQLiteOpenHelper(context,"publication_reporting.db",null,1),java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE metadata(name TEXT PRIMARY KEY,value TEXT NOT NULL)")
        db.execSQL("CREATE TABLE legacy_keys(effect_key TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE evidence(effect_key TEXT PRIMARY KEY,tuple_hash TEXT NOT NULL,disposition TEXT NOT NULL,evidence_method TEXT,reason TEXT NOT NULL,proof_digest TEXT,proof_evidence TEXT,recorded_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE alerts(alert_key TEXT PRIMARY KEY,kind TEXT NOT NULL,requested_at INTEGER,request_state TEXT NOT NULL DEFAULT 'PENDING')")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int)=Unit
    data class Alert(val key:String,val historical:Boolean)
    companion object {
        // Runtime health/startup previously opened independent helpers each cycle.
        // Keep one process-owned connection and serialize its reporting work so
        // concurrent opens do not repeatedly compete to set SQLite journal mode.
        // Read-only diagnostic processes retain their separate no-write reader.
        private val sharedLock = Any()
        private val sharedViews = mutableMapOf<String, PublicationEvidenceView>()
        fun <T> withShared(context: Context, block: (PublicationEvidenceView) -> T): T = synchronized(sharedLock) {
            val app = context.applicationContext
            val path = app.getDatabasePath("publication_reporting.db").absolutePath
            block(sharedViews.getOrPut(path) { PublicationEvidenceView(app) })
        }
        internal fun resetSharedForTests() = synchronized(sharedLock) {
            sharedViews.values.forEach { it.close() }; sharedViews.clear()
        }
        fun reportFrom(db:SQLiteDatabase,transactions:List<SideEffectTransaction>):Map<String,Any?> {
        val rows=db.rawQuery("SELECT effect_key,tuple_hash,disposition,evidence_method,proof_digest,proof_evidence FROM evidence",null).use { c ->
            buildMap {while(c.moveToNext())put(c.getString(0),listOf(c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5)))} }
        val legacy=db.rawQuery("SELECT effect_key FROM legacy_keys",null).use {c ->buildSet {while(c.moveToNext())add(c.getString(0))} }
        val cutover=db.rawQuery("SELECT value FROM metadata WHERE name='cutover'",null).use {if(it.moveToFirst())it.getString(0).toLong() else error("Reporting not initialized")}
        val publications=transactions.filter {it.capability in capabilities}
        fun reconciled(tx:SideEffectTransaction)=tx.state==SideEffectState.UNCERTAIN && rows[tx.idempotencyKey]?.let {
            it[0]==fingerprint(tx) && it[1]=="VERIFIED_BY_RECONCILIATION" && !it[3].isNullOrBlank() &&
                it[4]!=null && sha(it[4]!!)==it[3] && (it[2]=="public-metadata" ||
                (it[2]=="fresh-public-transition" && freshRecoveryProof(tx,it[4]!!,legacy,cutover)) ||
                (it[2]=="reviewed-native-publication" && reviewedNativeProof(tx,it[4]!!,legacy,cutover))) }==true
        val unknown=publications.filter {it.state in setOf(SideEffectState.UNCERTAIN,SideEffectState.ACTING,SideEffectState.VERIFICATION_PENDING) && !reconciled(it)}
        return mapOf("cohort" to "all-retained-original-created-at", "cutover" to cutover,"scope" to "this-device;original-target-retained;legacy-shop-may-be-unknown",
            "verifiedAtSend" to publications.count {it.state==SideEffectState.VERIFIED},
            "verifiedByReconciliation" to publications.count(::reconciled),"reconciliationMethods" to buildMap<String,Int> {
                put("public-metadata",publications.count {reconciled(it) && rows[it.idempotencyKey]?.get(2)=="public-metadata"})
                val fresh=publications.count {reconciled(it) && rows[it.idempotencyKey]?.get(2)=="fresh-public-transition"}
                if(fresh>0)put("fresh-public-transition",fresh)
                val native=publications.count {reconciled(it) && rows[it.idempotencyKey]?.get(2)=="reviewed-native-publication"}
                if(native>0)put("reviewed-native-publication",native)
            },
            "unconfirmed" to unknown.size,"historicalUnconfirmed" to unknown.count {it.idempotencyKey in legacy},
            "newUnconfirmed" to unknown.count {it.idempotencyKey !in legacy},
            "newAgedUnconfirmed" to unknown.count {it.idempotencyKey !in legacy && rows[it.idempotencyKey]?.get(1)=="UNRESOLVED_AGED"},
            "failedAsRecorded" to publications.count {it.state==SideEffectState.FAILED},
            "cancelled" to publications.count {it.state==SideEffectState.CANCELLED},
            "failureMeaning" to "FAILED does not itself establish non-publication",
            "originAttribution" to "not established by reconciliation", "gateChanged" to false,
            "originalProofMethods" to publications.filter(::reconciled).map { tx ->
                JSONObject(rows.getValue(tx.idempotencyKey)[4]!!).optString("method","unknown")
            }.groupingBy {it}.eachCount(),
            "alertRequests" to db.rawQuery("SELECT request_state,COUNT(*) FROM alerts GROUP BY request_state",null).use {c -> buildMap {while(c.moveToNext())put(c.getString(0),c.getInt(1))}},
            "accounts" to publications.groupBy {it.capability+":"+sha(it.target)}.mapValues {(_,items)-> mapOf("verifiedAtSend" to items.count {it.state==SideEffectState.VERIFIED},"verifiedByReconciliation" to items.count(::reconciled),"unconfirmed" to items.count {it in unknown},"failedAsRecorded" to items.count {it.state==SideEffectState.FAILED})},
            "platforms" to publications.groupBy {it.capability}.mapValues {(_,items)-> mapOf("verifiedAtSend" to items.count {it.state==SideEffectState.VERIFIED},"verifiedByReconciliation" to items.count(::reconciled),"unconfirmed" to items.count {it in unknown},"failedAsRecorded" to items.count {it.state==SideEffectState.FAILED})})
    }

        /** Only exact tuples already validated by YouTubeReceiptReconciliation
         * reach this view's proof map. Admit its known fresh transition method for
         * NEW work only; this cannot widen the 199 accepted historical proofs. */
        internal fun freshRecoveryProof(tx:SideEffectTransaction,proof:String,legacy:Set<String>,cutover:Long):Boolean {
            if(tx.capability!=CapabilityIds.POST_YOUTUBE_SHORT || tx.state!=SideEffectState.UNCERTAIN ||
                tx.idempotencyKey in legacy || tx.createdAt<cutover)return false
            return runCatching { val value=JSONObject(proof)
                value.optString("method")=="new_public_id_after_retained_pre_dispatch_inventory" &&
                    value.optString("source_key")==tx.idempotencyKey &&
                    value.optString("original_evidence")==tx.evidence &&
                    value.optString("video_id").matches(Regex("[A-Za-z0-9_-]{11}")) &&
                    value.optString("channel_id").matches(Regex("UC[A-Za-z0-9_-]{22}")) &&
                    value.optString("shop_scope").isNotBlank() &&
                    value.optString("caption_hash").matches(Regex("[a-f0-9]{64}")) &&
                    value.optLong("published_at")>0
            }.getOrDefault(false)
        }

        internal fun reviewedNativeProof(tx:SideEffectTransaction,proof:String,legacy:Set<String>,cutover:Long):Boolean =
            tx.idempotencyKey !in legacy && tx.createdAt>=cutover &&
                co.sanaa.agent.core.shorts.ReviewedNativeYouTubeReceipts.indexedProof(tx,proof)

        const val GRACE_MS=45L*60_000
        val capabilities=setOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_YOUTUBE_SHORT,CapabilityIds.POST_INSTAGRAM)
        fun sha(value:String):String=MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
        fun fingerprint(tx:SideEffectTransaction)=sha(listOf(tx.idempotencyKey,tx.capability,tx.target,tx.contentHash,tx.createdAt.toString(),tx.updatedAt.toString(),tx.evidence).joinToString("|") { sha(it) })
        fun aged(tx:SideEffectTransaction,now:Long)=tx.state==SideEffectState.UNCERTAIN && now>=maxOf(tx.createdAt,tx.updatedAt) && now-maxOf(tx.createdAt,tx.updatedAt)>=GRACE_MS
    }
    /** Captures exact pre-existing keys atomically; restart/clock changes never move this boundary. */
    @Synchronized fun initialize(transactions:List<SideEffectTransaction>,now:Long) {
        val db=writableDatabase;db.beginTransaction()
        try {
            if(!db.rawQuery("SELECT 1 FROM metadata WHERE name='cutover'",null).use { it.moveToFirst() }) {
                transactions.filter { it.capability in capabilities && it.state==SideEffectState.UNCERTAIN }.forEach { tx ->
                    db.execSQL("INSERT INTO legacy_keys VALUES(?)",arrayOf(tx.idempotencyKey))
                }
                db.execSQL("INSERT INTO metadata VALUES('cutover',?)",arrayOf(now.toString()))
            }
            db.setTransactionSuccessful()
        } finally {db.endTransaction()}
    }
    /** approvedProofs is the exact owner-accepted tuple/proof digest manifest, not general public proof acceptance. */
    @Synchronized fun refresh(transactions:List<SideEffectTransaction>,proofs:Map<String,String>,approvedProofs:Map<String,String>,now:Long):List<Alert> {
        val db=writableDatabase;db.beginTransaction()
        try {
            val cutover=db.rawQuery("SELECT value FROM metadata WHERE name='cutover'",null).use {
                check(it.moveToFirst()) { "Reporting cutover is unavailable" };it.getString(0).toLong() }
            val legacy=db.rawQuery("SELECT effect_key FROM legacy_keys",null).use { c -> buildSet {while(c.moveToNext())add(c.getString(0))} }
            val activeAgingAlerts=mutableSetOf<String>()
            for(tx in transactions.filter {it.capability in capabilities && it.state==SideEffectState.UNCERTAIN}) {
                val tuple=fingerprint(tx);val proof=proofs[tuple]
                val historicalAccepted=proof!=null && approvedProofs[tuple]==sha(proof)
                val freshAccepted=proof!=null && freshRecoveryProof(tx,proof,legacy,cutover)
                val nativeAccepted=proof!=null && reviewedNativeProof(tx,proof,legacy,cutover)
                val accepted=historicalAccepted || freshAccepted || nativeAccepted
                // Historical acceptance remains the immutable 199-item manifest.
                // New exact automatic recovery receipts are reported separately.
                if(accepted) {
                    val existing=db.rawQuery("SELECT tuple_hash,proof_digest FROM evidence WHERE effect_key=?",arrayOf(tx.idempotencyKey)).use { c ->
                        if(c.moveToFirst())c.getString(0) to c.getString(1) else null }
                    check(existing==null || existing.first==tuple) { "Reporting tuple changed; retain unresolved" }
                    if(existing?.second!=sha(proof!!)) check(db.insertWithOnConflict("evidence",null,ContentValues().apply {
                        put("effect_key",tx.idempotencyKey);put("tuple_hash",tuple);put("disposition","VERIFIED_BY_RECONCILIATION")
                        put("evidence_method",if(historicalAccepted) "public-metadata" else if(nativeAccepted) "reviewed-native-publication" else "fresh-public-transition")
                        put("reason",if(historicalAccepted) "owner-accepted-exact-historical-proof;origin-unknown" else if(nativeAccepted) "explicitly-reviewed-native-publication;original-transaction-retained;exact-publication-time-not-asserted" else "new-exact-original-upload-recovered;original-transaction-retained")
                        put("proof_digest",sha(proof!!));put("proof_evidence",proof);put("recorded_at",now)
                    },SQLiteDatabase.CONFLICT_REPLACE)!=-1L) { "Publication reporting proof write failed" }
                } else if(tx.idempotencyKey in legacy) {
                    db.insertWithOnConflict("evidence",null,ContentValues().apply {
                        put("effect_key",tx.idempotencyKey);put("tuple_hash",tuple);put("disposition","HISTORICAL")
                        putNull("evidence_method");put("reason","legacy-ledger-cutover;publication-unknown");put("recorded_at",now)
                    },SQLiteDatabase.CONFLICT_IGNORE)
                } else if(aged(tx,now)) {
                    db.insertWithOnConflict("evidence",null,ContentValues().apply {
                        put("effect_key",tx.idempotencyKey);put("tuple_hash",tuple);put("disposition","UNRESOLVED_AGED")
                        putNull("evidence_method");put("reason","new-item-unresolved-after-45-minutes;publication-unknown");put("recorded_at",now)
                    },SQLiteDatabase.CONFLICT_IGNORE)
                    val key="publication-age:"+sha(tx.idempotencyKey)
                    activeAgingAlerts.add(key)
                    db.execSQL("INSERT OR IGNORE INTO alerts(alert_key,kind) VALUES(?,'NEW_AGED')",arrayOf(key))
                }
            }
            if((report(transactions)["historicalUnconfirmed"] as Int)>0)
                db.execSQL("INSERT OR IGNORE INTO alerts(alert_key,kind) VALUES('publication-history-v1','HISTORICAL_DIGEST')")
            val result=db.rawQuery("SELECT alert_key,kind FROM alerts WHERE request_state='PENDING'",null).use { c ->
                buildList {while(c.moveToNext()) {
                    val key=c.getString(0);val historical=c.getString(1)=="HISTORICAL_DIGEST"
                    if(historical || key in activeAgingAlerts)add(Alert(key,historical))
                }} }
            db.setTransactionSuccessful();return result
        } finally {db.endTransaction()}
    }
    fun requestAccepted(key:String,now:Long) {
        writableDatabase.execSQL("UPDATE alerts SET requested_at=?,request_state='REQUEST_ACCEPTED_DELIVERY_UNPROVEN' WHERE alert_key=?",arrayOf(now,key))
    }
    /** Stored proof must still match this exact current original tuple. Read errors propagate, never become zero successes. */
    fun report(transactions:List<SideEffectTransaction>):Map<String,Any?> = reportFrom(readableDatabase,transactions)
    fun acceptedManifest():Map<String,String> {
        val json=JSONObject(context.assets.open("publication-accepted-199.json").bufferedReader().use {it.readText()})
        check(json.length()==199) {"Historical proof manifest incomplete"}
        return json.keys().asSequence().associateWith {json.getString(it)}
    }
}
