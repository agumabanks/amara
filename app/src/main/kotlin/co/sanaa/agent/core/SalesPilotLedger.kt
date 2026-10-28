package co.sanaa.agent.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.core.work.WorkItem
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.io.File
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Local-only measurement ledger. No names, messages, phone numbers, prompts or raw
 * errors are stored. The original event table is append-only; BP-21 adds an
 * opportunity ledger beside it so retries and restarts cannot inflate denominators.
 *
 * This is distinct from commerce funnel opportunities in AmaraMemory: this ledger
 * measures reliability eligibility and verified outcomes, not sales stages.
 */
class SalesPilotLedger(private val context: Context) : SQLiteOpenHelper(context, "amara_sales_pilot.db", null, 3), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        createEventTable(db)
        createMeasurementTables(db)
        addIngestionColumns(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive only. Existing events, receipts and pilot history are preserved.
        if (oldVersion < 2) createMeasurementTables(db)
        if (oldVersion < 3) addIngestionColumns(db)
    }

    private fun addIngestionColumns(db: SQLiteDatabase) {
        for (table in listOf("opportunities", "opportunity_events", "opportunity_corrections", "quality_reviews")) {
            // Legacy rows remain NULL: asserted event times are not ingestion evidence.
            db.execSQL("ALTER TABLE $table ADD COLUMN ingested_at INTEGER")
        }
    }

    private fun createEventTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, at INTEGER NOT NULL, scope TEXT NOT NULL, work TEXT NOT NULL, event TEXT NOT NULL, outcome TEXT NOT NULL, fields TEXT NOT NULL)")
        db.execSQL("CREATE INDEX scope_work_events ON events(scope,event,work,at)")
        db.execSQL("CREATE INDEX event_time ON events(at)")
    }

    private fun createMeasurementTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS opportunities (
            opportunity_id TEXT PRIMARY KEY,
            scope TEXT NOT NULL,
            work TEXT NOT NULL,
            workflow TEXT NOT NULL,
            eligible_at INTEGER NOT NULL,
            deadline_at INTEGER NOT NULL DEFAULT 0,
            cohort TEXT NOT NULL DEFAULT '',
            contract_version TEXT NOT NULL DEFAULT '',
            synthetic INTEGER NOT NULL DEFAULT 0,
            created_at INTEGER NOT NULL,
            build_code INTEGER NOT NULL DEFAULT 0,
            device_class TEXT NOT NULL DEFAULT '',
            UNIQUE(scope, work)
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS opportunity_scope_time ON opportunities(scope, eligible_at)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS opportunity_events (
            event_id TEXT PRIMARY KEY,
            opportunity_id TEXT NOT NULL,
            at INTEGER NOT NULL,
            kind TEXT NOT NULL,
            outcome TEXT NOT NULL,
            attempt_id TEXT NOT NULL DEFAULT '',
            transaction_id TEXT NOT NULL DEFAULT '',
            certainty TEXT NOT NULL DEFAULT 'UNKNOWN',
            reason_code TEXT NOT NULL DEFAULT '',
            evidence_ref TEXT NOT NULL DEFAULT ''
        )""")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS opportunity_event_once ON opportunity_events(opportunity_id, kind, attempt_id, outcome, reason_code)")
        db.execSQL("CREATE INDEX IF NOT EXISTS opportunity_events_time ON opportunity_events(opportunity_id, at)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS opportunity_corrections (
            correction_id TEXT PRIMARY KEY,
            opportunity_id TEXT NOT NULL,
            supersedes_event_id TEXT NOT NULL,
            at INTEGER NOT NULL,
            corrected_kind TEXT NOT NULL,
            corrected_outcome TEXT NOT NULL,
            reason_code TEXT NOT NULL,
            reviewer TEXT NOT NULL
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS opportunity_corrections_opportunity ON opportunity_corrections(opportunity_id, at)")
        db.execSQL("""CREATE TABLE IF NOT EXISTS quality_reviews (
            review_id TEXT PRIMARY KEY,
            opportunity_id TEXT NOT NULL,
            at INTEGER NOT NULL,
            rubric_version TEXT NOT NULL,
            reviewer TEXT NOT NULL,
            factual_correct INTEGER NOT NULL,
            relevant INTEGER NOT NULL,
            language_tone INTEGER NOT NULL,
            routing_correct INTEGER NOT NULL,
            critical_defect TEXT NOT NULL DEFAULT '',
            notes_code TEXT NOT NULL DEFAULT ''
        )""")
        db.execSQL("CREATE INDEX IF NOT EXISTS quality_reviews_opportunity ON quality_reviews(opportunity_id, at)")
    }

    private fun id(value: String): String {
        val prefs = context.getSharedPreferences("sales_pilot_identity", Context.MODE_PRIVATE)
        val salt = synchronized(lock) {
            prefs.getString("salt", null) ?: java.util.UUID.randomUUID().toString().also {
                check(prefs.edit().putString("salt", it).commit())
            }
        }
        return ContentHashing.hash("$salt:$value")
    }

    private fun code(value: String, max: Int = 80): String {
        require(value.matches(Regex("[A-Za-z0-9_-]{1,$max}"))) { "Measurement codes must be bounded identifiers" }
        return value
    }

    private fun reference(value: String, max: Int = 100): String {
        require(value.matches(Regex("[A-Za-z0-9_.:-]{0,$max}"))) { "Measurement references must be bounded identifiers" }
        return value
    }

    fun record(key: String, scope: String, event: String, outcome: String, durationMs: Long = 0, ageMs: Long = 0, attempt: Int = 0, now: Long = System.currentTimeMillis(), kind: String = "", reasonCode: String = "") {
        require(event in setOf("work", "reply", "engagement", "context", "manager", "delivery", "inbound", "admission"))
        require(Regex("[A-Za-z0-9_]{1,80}").matches(outcome))
        require(kind.isEmpty() || Regex("[A-Z_]{1,80}").matches(kind))
        require(reasonCode.isEmpty() || Regex("[A-Z_]{1,80}").matches(reasonCode))
        val row = JSONObject().put("schema_version", 2).put("build", co.sanaa.agent.BuildConfig.VERSION_CODE)
            .put("at", now).put("event", event).put("outcome", outcome).put("work_id", id("$scope:$key"))
            .put("scope_id", id(scope)).put("kind", kind).put("reason_code", reasonCode).put("attempt", attempt.coerceIn(0, 10000))
            .put("duration_ms", durationMs.coerceAtLeast(0)).put("inbound_age_ms", ageMs.coerceAtLeast(0))
        val identity = java.util.UUID.randomUUID().toString()
        row.put("event_id", identity)
        synchronized(lock) {
            // Suppress a repeated observation, not a return to an earlier state.
            val previous = readableDatabase.rawQuery(
                "SELECT outcome,fields FROM events WHERE scope=? AND work=? AND event=? ORDER BY rowid DESC LIMIT 1",
                arrayOf(id(scope), id("$scope:$key"), event)).use { c ->
                if (c.moveToFirst()) JSONObject(c.getString(1)) else null
            }
            if (previous?.optString("outcome") == outcome && previous.optInt("attempt") == attempt.coerceIn(0, 10000) &&
                previous.optString("kind") == kind && previous.optString("reason_code") == reasonCode) return
            val values = ContentValues().apply {
                put("id", identity); put("at", now); put("scope", id(scope)); put("work", id("$scope:$key"))
                put("event", event); put("outcome", outcome); put("fields", row.toString())
            }
            if (writableDatabase.insertWithOnConflict("events", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L) return
            writableDatabase.delete("events", "at < ?", arrayOf((now - 14 * 86_400_000L).toString()))
            writableDatabase.execSQL("DELETE FROM events WHERE id IN (SELECT id FROM events ORDER BY at DESC LIMIT -1 OFFSET 100000)")
            val file = File(context.filesDir, "sales-pilot-${Instant.ofEpochMilli(now).atZone(ZoneOffset.UTC).toLocalDate()}.jsonl")
            // Explicit cap prevents a busy pilot filling the phone. DB remains the report source.
            if (file.length() < 4 * 1024 * 1024) file.appendText(row.toString() + "\n")
            context.filesDir.listFiles().orEmpty().filter {
                it.name.matches(Regex("sales-pilot-\\d{4}-\\d{2}-\\d{2}\\.jsonl")) && it.lastModified() < now - 14 * 86_400_000L
            }.forEach { it.delete() }
        }
    }

    /**
     * Open (or return) the single opportunity for a verified scope + original work key.
     * The original eligible timestamp is never overwritten by a retry or restart.
     */
    fun opportunity(scope: String, workKey: String, workflow: String, eligibleAt: Long,
                    deadlineAt: Long = 0, cohort: String = "", contractVersion: String = "",
                    synthetic: Boolean = false, buildCode: Int = co.sanaa.agent.BuildConfig.VERSION_CODE,
                    deviceClass: String = ""): String {
        require(scope.isNotBlank() && workKey.isNotBlank()) { "Opportunity needs a verified scope and work key" }
        code(workflow, 60)
        require(cohort.isEmpty() || cohort.matches(Regex("[A-Za-z0-9_]{1,60}")))
        require(contractVersion.isEmpty() || contractVersion.matches(Regex("[A-Za-z0-9_-]{1,60}")))
        require(deviceClass.isEmpty() || deviceClass.matches(Regex("[A-Za-z0-9_]{1,40}")))
        require(eligibleAt > 0) { "Opportunity needs the original eligible time" }
        val scopeId = id(scope)
        val workId = id("$scope:$workKey")
        val opportunityId = id("opportunity:$scope:$workKey")
        synchronized(lock) {
            writableDatabase.execSQL(
                "INSERT OR IGNORE INTO opportunities(opportunity_id,scope,work,workflow,eligible_at,deadline_at,cohort,contract_version,synthetic,created_at,build_code,device_class,ingested_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any>(opportunityId, scopeId, workId, workflow, eligibleAt, deadlineAt.coerceAtLeast(0), cohort,
                    contractVersion, if (synthetic) 1 else 0, System.currentTimeMillis(), buildCode, deviceClass, System.currentTimeMillis()))
        }
        return opportunityId
    }

    /** Explicit practice cohort: never contributes to default real-pilot reports. */
    fun draftPracticeOpportunity(scope:String,requestKey:String,at:Long):String=synchronized(lock) {
        val existing=readableDatabase.rawQuery("SELECT opportunity_id FROM opportunities WHERE scope=? AND work=?",
            arrayOf(id(scope),id("$scope:$requestKey"))).use { if(it.moveToFirst())it.getString(0) else null }
        if(existing!=null)return existing
        val count=readableDatabase.rawQuery("SELECT COUNT(*) FROM opportunities WHERE scope=?",arrayOf(id(scope))).use { it.moveToFirst();it.getInt(0) }
        check(count<10000) { "PRACTICE_DIAGNOSTICS_FULL" }
        opportunity(scope,requestKey,"PUBLIC_MARKETING_DRAFT_PRACTICE",at,
            cohort="public_draft_practice_v1",contractVersion="public-marketing-draft-v1",synthetic=true)
    }
    fun draftPracticeSummary(scope:String,since:Long,until:Long):JSONObject=synchronized(lock) {
        require(until>since)
        val args=arrayOf(until.toString(),id(scope),since.toString(),until.toString())
        val where="o.scope=? AND o.eligible_at>=? AND o.eligible_at<? AND o.synthetic=1 AND o.cohort='public_draft_practice_v1'"
        fun count(condition:String):Int=readableDatabase.rawQuery(
            "SELECT COUNT(DISTINCT o.opportunity_id) FROM opportunities o LEFT JOIN opportunity_events e ON o.opportunity_id=e.opportunity_id AND e.at<=? WHERE $where AND ($condition)",args).use { it.moveToFirst();it.getInt(0) }
        val total=count("1=1")
        val terminal=count("e.kind IN ('BLOCKED','FAILED','UNCERTAIN') OR e.outcome='UNREVIEWED_DRAFT_READY'")
        val reasons=JSONObject()
        readableDatabase.rawQuery("SELECT e.reason_code,COUNT(DISTINCT o.opportunity_id) FROM opportunities o JOIN opportunity_events e ON o.opportunity_id=e.opportunity_id AND e.at<=? WHERE $where AND e.reason_code<>'' GROUP BY e.reason_code",args).use {
            while(it.moveToNext())reasons.put(it.getString(0),it.getInt(1))
        }
        JSONObject().put("blocker_reasons",reasons).put("mode","PRACTICE_ONLY").put("since",since).put("until",until)
            .put("requests",total).put("blocked",count("e.kind='BLOCKED'"))
            .put("failed",count("e.kind IN ('FAILED','UNCERTAIN')"))
            .put("model_attempted",count("e.kind='ATTEMPTED'"))
            .put("draft_stored",count("e.kind='ADMITTED' AND e.outcome='DRAFT_STORED'"))
            .put("draft_ready",count("e.kind='ADMITTED' AND e.outcome='UNREVIEWED_DRAFT_READY'"))
            .put("pending",total-terminal).put("production_score",JSONObject.NULL)
            .put("verified_delivery",0).put("independent_quality_reviews",0)
    }

    /** Append one measurement event. Returns null when the opportunity is unknown or the exact event is already retained. */
    fun event(opportunityId: String, kind: String, outcome: String, at: Long = System.currentTimeMillis(),
              attemptId: String = "", transactionId: String = "", certainty: String = "UNKNOWN",
              reasonCode: String = "", evidenceRef: String = ""): String? {
        require(kind in EVENT_KINDS)
        code(outcome)
        require(certainty in CERTAINTIES)
        require(reasonCode.isEmpty() || reasonCode.matches(Regex("[A-Z_]{1,80}")))
        reference(attemptId)
        reference(transactionId)
        reference(evidenceRef)
        synchronized(lock) {
            val exists = readableDatabase.rawQuery("SELECT 1 FROM opportunities WHERE opportunity_id=?", arrayOf(opportunityId)).use { it.moveToFirst() }
            if (!exists) return null
            val eventId = UUID.randomUUID().toString()
            val values = ContentValues().apply {
                put("event_id", eventId); put("opportunity_id", opportunityId); put("at", at); put("kind", kind)
                put("outcome", outcome); put("attempt_id", attemptId); put("transaction_id", transactionId)
                put("certainty", certainty); put("reason_code", reasonCode); put("evidence_ref", evidenceRef)
                put("ingested_at", System.currentTimeMillis())
            }
            return if (writableDatabase.insertWithOnConflict("opportunity_events", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1L)
                null else eventId
        }
    }

    /** Documented denominator exclusion. The original opportunity and events remain. */
    fun exclude(opportunityId: String, reason: String, at: Long = System.currentTimeMillis(), evidenceRef: String = ""): Boolean {
        require(reason in EXCLUSION_REASONS) { "Undocumented exclusion reason" }
        return event(opportunityId, "EXCLUDED", reason, at, certainty = "NOT_APPLICABLE", reasonCode = reason, evidenceRef = evidenceRef) != null
    }

    /** Append a correction that supersedes one prior event. No original row is changed or deleted. */
    fun correct(opportunityId: String, supersedesEventId: String, kind: String, outcome: String,
                reasonCode: String, reviewer: String, at: Long = System.currentTimeMillis()): Boolean {
        require(kind in EVENT_KINDS && kind != "EXCLUDED" && kind != "CORRECTION")
        code(outcome)
        code(reasonCode)
        reference(reviewer)
        synchronized(lock) {
            val belongs = readableDatabase.rawQuery(
                "SELECT 1 FROM opportunity_events WHERE event_id=? AND opportunity_id=?", arrayOf(supersedesEventId, opportunityId)
            ).use { it.moveToFirst() }
            if (!belongs) return false
            val values = ContentValues().apply {
                put("correction_id", UUID.randomUUID().toString()); put("opportunity_id", opportunityId)
                put("supersedes_event_id", supersedesEventId); put("at", at); put("corrected_kind", kind)
                put("corrected_outcome", outcome); put("reason_code", reasonCode); put("reviewer", reviewer)
                put("ingested_at", System.currentTimeMillis())
            }
            return writableDatabase.insertWithOnConflict("opportunity_corrections", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        }
    }

    /** Append an independent quality review. Correctness requires all rubric fields and no critical defect. */
    fun review(opportunityId: String, rubricVersion: String, reviewer: String, factualCorrect: Boolean,
               relevant: Boolean, languageTone: Boolean, routingCorrect: Boolean,
               criticalDefect: String = "", notesCode: String = "", at: Long = System.currentTimeMillis()): Boolean {
        code(rubricVersion, 40)
        reference(reviewer)
        require(criticalDefect.isEmpty() || criticalDefect.matches(Regex("[A-Z_]{1,60}")))
        require(notesCode.isEmpty() || notesCode.matches(Regex("[A-Z_]{1,60}")))
        synchronized(lock) {
            val exists = readableDatabase.rawQuery("SELECT 1 FROM opportunities WHERE opportunity_id=?", arrayOf(opportunityId)).use { it.moveToFirst() }
            if (!exists) return false
            val values = ContentValues().apply {
                put("review_id", UUID.randomUUID().toString()); put("opportunity_id", opportunityId); put("at", at)
                put("rubric_version", rubricVersion); put("reviewer", reviewer)
                put("factual_correct", if (factualCorrect) 1 else 0); put("relevant", if (relevant) 1 else 0)
                put("language_tone", if (languageTone) 1 else 0); put("routing_correct", if (routingCorrect) 1 else 0)
                put("critical_defect", criticalDefect); put("notes_code", notesCode)
                put("ingested_at", System.currentTimeMillis())
            }
            return writableDatabase.insertWithOnConflict("quality_reviews", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
        }
    }

    fun opportunityById(opportunityId: String): JSONObject? = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM opportunities WHERE opportunity_id=?", arrayOf(opportunityId)).use { c ->
            if (!c.moveToFirst()) null else opportunityJson(c)
        }
    }

    fun opportunityEvents(opportunityId: String): List<JSONObject> = synchronized(lock) {
        readableDatabase.rawQuery("SELECT * FROM opportunity_events WHERE opportunity_id=? ORDER BY at,rowid", arrayOf(opportunityId)).use { c ->
            buildList {
                while (c.moveToNext()) add(JSONObject()
                    .put("event_id", c.getString(0)).put("opportunity_id", c.getString(1)).put("at", c.getLong(2))
                    .put("kind", c.getString(3)).put("outcome", c.getString(4)).put("attempt_id", c.getString(5))
                    .put("transaction_id", c.getString(6)).put("certainty", c.getString(7))
                    .put("reason_code", c.getString(8)).put("evidence_ref", c.getString(9))
                    .put("ingested_at", if (c.isNull(c.getColumnIndexOrThrow("ingested_at"))) JSONObject.NULL else c.getLong(c.getColumnIndexOrThrow("ingested_at"))))
            }
        }
    }

    fun firstObservedAt(scope: String): Long? = readableDatabase.rawQuery("SELECT MIN(at) FROM events WHERE scope=?", arrayOf(id(scope))).use {
        if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null
    }

    fun counts(scope: String, since: Long, until: Long): Map<String, Int> = readableDatabase.rawQuery(
        """SELECT e.event || ':' || e.outcome,COUNT(*) FROM events e WHERE e.scope=? AND e.at>=? AND e.at<?
          AND (e.event NOT IN ('reply','delivery') OR NOT EXISTS (
            SELECT 1 FROM events newer WHERE newer.scope=e.scope AND newer.event=e.event AND newer.work=e.work
              AND (newer.at>e.at OR (newer.at=e.at AND newer.rowid>e.rowid))
              AND newer.at<?)) GROUP BY e.event,e.outcome""",
        arrayOf(id(scope), since.toString(), until.toString(), until.toString())).use { c ->
        buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
    }

    private data class Opp(val id: String, val scope: String, val work: String, val workflow: String,
                           val eligibleAt: Long, val deadlineAt: Long, val cohort: String,
                           val contractVersion: String, val synthetic: Boolean, val buildCode: Int)

    private data class Ev(val id: String, val at: Long, val kind: String, val outcome: String,
                          val certainty: String, val order: Long)

    private fun opportunityJson(c: android.database.Cursor): JSONObject = JSONObject()
        .put("opportunity_id", c.getString(c.getColumnIndexOrThrow("opportunity_id")))
        .put("scope_id", c.getString(c.getColumnIndexOrThrow("scope")))
        .put("work_id", c.getString(c.getColumnIndexOrThrow("work")))
        .put("workflow", c.getString(c.getColumnIndexOrThrow("workflow")))
        .put("eligible_at", c.getLong(c.getColumnIndexOrThrow("eligible_at")))
        .put("deadline_at", c.getLong(c.getColumnIndexOrThrow("deadline_at")))
        .put("cohort", c.getString(c.getColumnIndexOrThrow("cohort")))
        .put("contract_version", c.getString(c.getColumnIndexOrThrow("contract_version")))
        .put("synthetic", c.getInt(c.getColumnIndexOrThrow("synthetic")) == 1)
        .put("build_code", c.getInt(c.getColumnIndexOrThrow("build_code")))
        .put("device_class", c.getString(c.getColumnIndexOrThrow("device_class")))

    /**
     * Matured-cohort report. Counts opportunities, never events, so a
     * retry cannot create another success. Corrections are applied without mutating
     * the original event rows.
     */
    fun report(scope: String, since: Long, until: Long, cohort: String? = null,
               includeSynthetic: Boolean = false, maturityWindowMs: Long = 86_400_000L,
               knowledgeUntil: Long? = null): JSONObject = synchronized(lock) {
        require(until > since) { "Report window is invalid" }
        require(maturityWindowMs > 0) { "Maturity window must be positive" }
        require(knowledgeUntil == null || knowledgeUntil > 0) { "Knowledge cutoff must be positive" }
        require(knowledgeUntil == null || knowledgeUntil <= System.currentTimeMillis()) { "Knowledge cutoff cannot be in the future" }
        val rows = mutableListOf<Opp>()
        val where = StringBuilder("scope=? AND eligible_at>=? AND eligible_at<?")
        val args = mutableListOf(id(scope), since.toString(), until.toString())
        if (!cohort.isNullOrBlank()) { where.append(" AND cohort=?"); args.add(cohort) }
        if (!includeSynthetic) where.append(" AND synthetic=0")
        if (knowledgeUntil != null) {
            val unknown = readableDatabase.rawQuery("SELECT 1 FROM opportunities WHERE $where AND ingested_at IS NULL LIMIT 1", args.toTypedArray()).use { it.moveToFirst() }
            check(!unknown) { "INGESTION_PROVENANCE_UNKNOWN" }
            where.append(" AND ingested_at<=?"); args.add(knowledgeUntil.toString())
        }
        readableDatabase.rawQuery("SELECT * FROM opportunities WHERE $where ORDER BY eligible_at,opportunity_id", args.toTypedArray()).use { c ->
            while (c.moveToNext()) rows.add(Opp(
                c.getString(c.getColumnIndexOrThrow("opportunity_id")),
                c.getString(c.getColumnIndexOrThrow("scope")),
                c.getString(c.getColumnIndexOrThrow("work")),
                c.getString(c.getColumnIndexOrThrow("workflow")),
                c.getLong(c.getColumnIndexOrThrow("eligible_at")),
                c.getLong(c.getColumnIndexOrThrow("deadline_at")),
                c.getString(c.getColumnIndexOrThrow("cohort")),
                c.getString(c.getColumnIndexOrThrow("contract_version")),
                c.getInt(c.getColumnIndexOrThrow("synthetic")) == 1,
                c.getInt(c.getColumnIndexOrThrow("build_code"))))
        }
        var excluded = 0; var immature = 0; var matured = 0
        var attempted = 0; var dispatched = 0; var verified = 0; var uncertain = 0; var failed = 0
        var blocked = 0; var ownerHandled = 0; var handoffPending = 0; var pending = 0
        var missingObservation = 0; var restatements = 0
        val latencies = mutableListOf<Long>()
        val builds = sortedSetOf<Int>()
        var reviews = 0; var reviewRecords = 0; var reviewCorrect = 0; var criticalDefects = 0
        for (opp in rows) {
            if (knowledgeUntil != null) {
                for (table in listOf("opportunity_events", "opportunity_corrections", "quality_reviews")) {
                    val unknown = readableDatabase.rawQuery("SELECT 1 FROM $table WHERE opportunity_id=? AND at<=? AND ingested_at IS NULL LIMIT 1", arrayOf(opp.id, until.toString())).use { it.moveToFirst() }
                    check(!unknown) { "INGESTION_PROVENANCE_UNKNOWN" }
                }
            }
            val knownClause = if (knowledgeUntil == null) "" else " AND ingested_at<=${knowledgeUntil}"
            val events = mutableListOf<Ev>()
            var order = 0L
            opportunityEvents(opp.id).filter { it.getLong("at") <= until && (knowledgeUntil == null || (!it.isNull("ingested_at") && it.getLong("ingested_at") <= knowledgeUntil)) }.forEach { e ->
                events.add(Ev(e.getString("event_id"), e.getLong("at"), e.getString("kind"),
                    e.getString("outcome"), e.getString("certainty"), order++))
            }
            // A reviewer may revise the same original more than once. Retain all
            // audit rows, but only the latest correction of each original is effective.
            val effectiveCorrections = linkedMapOf<String, Ev>()
            readableDatabase.rawQuery("SELECT * FROM opportunity_corrections WHERE opportunity_id=? AND at<=?$knownClause ORDER BY at,rowid", arrayOf(opp.id, until.toString())).use { c ->
                while (c.moveToNext()) {
                    val superseded = c.getString(c.getColumnIndexOrThrow("supersedes_event_id"))
                    val original = events.firstOrNull { it.id == superseded } ?: continue
                    if (c.getLong(c.getColumnIndexOrThrow("at")) < original.at) continue
                    restatements++
                    effectiveCorrections[superseded] = Ev("correction:${c.getString(c.getColumnIndexOrThrow("correction_id"))}",
                        c.getLong(c.getColumnIndexOrThrow("at")), c.getString(c.getColumnIndexOrThrow("corrected_kind")),
                        c.getString(c.getColumnIndexOrThrow("corrected_outcome")), "CORRECTED", order++)
                }
            }
            events.removeAll { it.id in effectiveCorrections }
            events.addAll(effectiveCorrections.values)
            val kinds = events.map { it.kind }.toSet()
            val matureAt = if (opp.deadlineAt > 0) opp.deadlineAt else opp.eligibleAt + maturityWindowMs
            val isMatured = matureAt <= until
            val delivery = events.filter { it.kind in DELIVERY_KINDS }.maxWithOrNull(compareBy<Ev> { it.at }.thenBy { it.order })
            val hasExclusion = events.any { it.kind == "EXCLUDED" }
            if (hasExclusion && delivery == null) { excluded++; continue }
            if (!isMatured) { immature++; continue }
            matured++
            val wasAttempted = kinds.any { it in ATTEMPT_KINDS }
            if (wasAttempted) attempted++
            if (kinds.any { it == "DISPATCHED" || it == "VERIFIED" }) dispatched++
            if (kinds.contains("BLOCKED")) blocked++
            if (kinds.contains("OWNER_HANDLED")) ownerHandled++
            if (kinds.contains("HANDOFF_PENDING")) handoffPending++
            when (delivery?.kind) {
                "VERIFIED" -> { verified++; latencies.add((delivery.at - opp.eligibleAt).coerceAtLeast(0)) }
                "UNCERTAIN" -> uncertain++
                "FAILED" -> failed++
                else -> { pending++; if (!wasAttempted) missingObservation++ }
            }
            builds.add(opp.buildCode)
            reviewRecords += readableDatabase.rawQuery("SELECT COUNT(*) FROM quality_reviews WHERE opportunity_id=? AND at<=?$knownClause", arrayOf(opp.id, until.toString())).use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
            // Re-reviewing one inquiry is a revision, not an independent sample.
            readableDatabase.rawQuery("SELECT factual_correct,relevant,language_tone,routing_correct,critical_defect FROM quality_reviews WHERE opportunity_id=? AND at<=?$knownClause ORDER BY at DESC,rowid DESC LIMIT 1", arrayOf(opp.id, until.toString())).use { c ->
                while (c.moveToNext()) {
                    reviews++
                    val correct = c.getInt(0) == 1 && c.getInt(1) == 1 && c.getInt(2) == 1 && c.getInt(3) == 1 && c.getString(4).isEmpty()
                    if (correct) reviewCorrect++
                    if (c.getString(4).isNotEmpty()) criticalDefects++
                }
            }
        }
        latencies.sort()
        val verifiedInterval = wilson(verified, matured)
        val qualityInterval = wilson(reviewCorrect, reviews)
        JSONObject()
            .put("schema_version", 2)
            .put("generated_at", System.currentTimeMillis())
            .put("provenance", JSONObject()
                .put("status", "INGESTION_TIME_UNVERIFIED")
                .put("historical_reconstruction_verified", false)
                .put("explanation", "Late or backdated records can change a regenerated report; ingestion times and original reports are not fully preserved.")
                .put("knowledge_cutoff", knowledgeUntil ?: JSONObject.NULL)
                .put("clock", "LOCAL_UNVERIFIED"))
            .put("scope_id", id(scope))
            .put("window", JSONObject().put("since", since).put("until", until).put("maturity_window_ms", maturityWindowMs))
            .put("cohort", cohort ?: "")
            .put("include_synthetic", includeSynthetic)
            .put("total", rows.size)
            .put("excluded", excluded)
            .put("eligible", rows.size - excluded)
            .put("matured", matured)
            .put("immature", immature)
            .put("attempted", attempted)
            .put("dispatched", dispatched)
            .put("verified", verified)
            .put("uncertain", uncertain)
            .put("failed", failed)
            .put("blocked", blocked)
            .put("owner_handled", ownerHandled)
            .put("handoff_pending", handoffPending)
            .put("pending", pending)
            .put("missing_observation", missingObservation)
            .put("restatements", restatements)
            .put("latency", JSONObject().put("n", latencies.size)
                .put("p50_ms", percentile(latencies, 0.50)).put("p95_ms", percentile(latencies, 0.95)))
            .put("verified_interval", JSONObject().put("low", verifiedInterval[0]).put("high", verifiedInterval[1]))
            .put("quality", JSONObject().put("reviews", reviews).put("review_records", reviewRecords)
                .put("correct", reviewCorrect).put("incorrect", reviews - reviewCorrect)
                .put("critical_defects", criticalDefects)
                .put("interval", JSONObject().put("low", qualityInterval[0]).put("high", qualityInterval[1])))
            .put("builds", JSONArray(builds.toList()))
            .put("synthetic_records", rows.count { it.synthetic })
    }

    companion object {
        private val lock = Any()
        internal val EVENT_KINDS = setOf("ELIGIBLE", "EXCLUDED", "ADMITTED", "DEFERRED", "BLOCKED",
            "ATTEMPTED", "DISPATCHED", "VERIFIED", "UNCERTAIN", "FAILED", "OWNER_HANDLED", "HANDOFF_PENDING")
        internal val CERTAINTIES = setOf("VERIFIED", "UNCERTAIN", "UNKNOWN", "NOT_APPLICABLE", "CORRECTED")
        internal val EXCLUSION_REASONS = setOf("SPAM", "DUPLICATE", "OPT_OUT", "OUT_OF_SCOPE", "SYNTHETIC")
        internal val DELIVERY_KINDS = setOf("VERIFIED", "UNCERTAIN", "FAILED")
        internal val ATTEMPT_KINDS = setOf("ATTEMPTED", "DISPATCHED", "VERIFIED", "UNCERTAIN", "FAILED")

        internal fun percentile(sorted: List<Long>, p: Double): Long {
            if (sorted.isEmpty()) return 0
            val rank = ceil(p * sorted.size).toInt().coerceIn(1, sorted.size)
            return sorted[rank - 1]
        }

        /** 95% Wilson score interval; returns [low, high], or [0,0] with no observations. */
        internal fun wilson(successes: Int, n: Int, z: Double = 1.96): DoubleArray {
            if (n <= 0) return doubleArrayOf(0.0, 0.0)
            val p = successes.toDouble() / n
            val denom = 1 + z * z / n
            val centre = (p + z * z / (2 * n)) / denom
            val margin = z * sqrt((p * (1 - p) + z * z / (4 * n)) / n) / denom
            return doubleArrayOf((centre - margin).coerceIn(0.0, 1.0), (centre + margin).coerceIn(0.0, 1.0))
        }
    }
}
