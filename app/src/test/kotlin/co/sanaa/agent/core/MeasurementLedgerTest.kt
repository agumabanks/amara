package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class MeasurementLedgerTest {
    private fun context(): Context = ApplicationProvider.getApplicationContext<Context>().also {
        it.deleteDatabase("amara_sales_pilot.db")
        it.deleteDatabase("amara_client_coverage.db")
        it.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE).edit()
            .clear().putBoolean("enabled", true).putString("scope", "shop:7")
            .putString("consent_revision", "synthetic-v1").putLong("expires_at", Long.MAX_VALUE).commit()
    }

    private fun open(): SalesPilotLedger = SalesPilotLedger(context())

    @Test fun localKnowledgeCutoffSeparatesLateRecordsAndIncludesBoundary() {
        open().use { l ->
            val a=l.opportunity("shop:a","one","WHATSAPP_INQUIRY",1000)
            val late=l.opportunity("shop:a","late","WHATSAPP_INQUIRY",1000)
            val other=l.opportunity("shop:b","other","WHATSAPP_INQUIRY",1000)
            val initial=l.event(a,"UNCERTAIN","UNKNOWN",2000)!!
            l.event(a,"VERIFIED","REPLY_VERIFIED",3000,certainty="VERIFIED")
            l.correct(a,initial,"FAILED","FAIL","REVIEW","reviewer",2500)
            l.review(a,"v1","reviewer",true,true,true,true,at=3000)
            val db=l.writableDatabase
            db.execSQL("UPDATE opportunities SET ingested_at=5000 WHERE opportunity_id=?",arrayOf(a))
            db.execSQL("UPDATE opportunities SET ingested_at=5001 WHERE opportunity_id=?",arrayOf(late))
            db.execSQL("UPDATE opportunities SET ingested_at=NULL WHERE opportunity_id=?",arrayOf(other))
            db.execSQL("UPDATE opportunity_events SET ingested_at=5000 WHERE event_id=?",arrayOf(initial))
            db.execSQL("UPDATE opportunity_events SET ingested_at=5001 WHERE opportunity_id=? AND event_id<>?",arrayOf(a,initial))
            db.execSQL("UPDATE opportunity_corrections SET ingested_at=5001 WHERE opportunity_id=?",arrayOf(a))
            db.execSQL("UPDATE quality_reviews SET ingested_at=5001 WHERE opportunity_id=?",arrayOf(a))
            val early=l.report("shop:a",0,10000,maturityWindowMs=1000,knowledgeUntil=5000)
            assertEquals(1,early.getInt("total"));assertEquals(1,early.getInt("uncertain"))
            assertEquals(0,early.getInt("verified"));assertEquals(0,early.getInt("restatements"))
            assertEquals(0,early.getJSONObject("quality").getInt("reviews"))
            assertFalse(early.getJSONObject("provenance").getBoolean("historical_reconstruction_verified"))
            val later=l.report("shop:a",0,10000,maturityWindowMs=1000,knowledgeUntil=5001)
            assertEquals(2,later.getInt("total"));assertEquals(1,later.getInt("verified"))
            assertEquals(1,later.getInt("restatements"));assertEquals(1,later.getJSONObject("quality").getInt("reviews"))
        }
    }

    @Test fun localKnowledgeViewFailsClosedForUnknownRelevantLegacyTimes() {
        open().use { l ->
            val o=l.opportunity("shop:a","one","WHATSAPP_INQUIRY",1000)
            val e=l.event(o,"UNCERTAIN","UNKNOWN",2000)!!
            l.correct(o,e,"FAILED","FAIL","REVIEW","reviewer",2500)
            l.review(o,"v1","reviewer",true,true,true,true,at=3000)
            val db=l.writableDatabase
            for (table in listOf("opportunities","opportunity_events","opportunity_corrections","quality_reviews")) {
                db.execSQL("UPDATE $table SET ingested_at=NULL")
                val error=assertThrows(IllegalStateException::class.java) {
                    l.report("shop:a",0,10000,maturityWindowMs=1000,knowledgeUntil=System.currentTimeMillis())
                }
                assertEquals("INGESTION_PROVENANCE_UNKNOWN",error.message)
                db.execSQL("UPDATE $table SET ingested_at=5000")
            }
            assertEquals(1,l.report("shop:a",0,10000,maturityWindowMs=1000,knowledgeUntil=5000).getInt("total"))
        }
    }

    @Test fun localKnowledgeViewRejectsFutureCutoffs() {
        open().use { l ->
            assertThrows(IllegalArgumentException::class.java) {
                l.report("shop",0,10000,maturityWindowMs=1000,knowledgeUntil=Long.MAX_VALUE)
            }
        }
    }

    @Test fun localKnowledgeViewScopesUnknownRowsAndDoesNotApplyCorrectionToUnseenEvent() {
        open().use { l ->
            val chosen=l.opportunity("shop:a","selected","WHATSAPP_INQUIRY",1000,cohort="selected")
            val wrongCohort=l.opportunity("shop:a","other-cohort","WHATSAPP_INQUIRY",1000,cohort="other")
            val synthetic=l.opportunity("shop:a","synthetic","WHATSAPP_INQUIRY",1000,cohort="selected",synthetic=true)
            val lateEvent=l.event(chosen,"UNCERTAIN","UNKNOWN",2000)!!
            l.correct(chosen,lateEvent,"VERIFIED","REPLY_VERIFIED","REVIEW","reviewer",3000)
            val db=l.writableDatabase
            db.execSQL("UPDATE opportunities SET ingested_at=4000 WHERE opportunity_id=?",arrayOf(chosen))
            db.execSQL("UPDATE opportunities SET ingested_at=NULL WHERE opportunity_id IN (?,?)",arrayOf(wrongCohort,synthetic))
            db.execSQL("UPDATE opportunity_events SET ingested_at=6000 WHERE event_id=?",arrayOf(lateEvent))
            db.execSQL("UPDATE opportunity_corrections SET ingested_at=4000 WHERE opportunity_id=?",arrayOf(chosen))
            val r=l.report("shop:a",0,10000,cohort="selected",maturityWindowMs=1000,knowledgeUntil=5000)
            assertEquals(1,r.getInt("total"));assertEquals(1,r.getInt("pending"));assertEquals(0,r.getInt("verified"));assertEquals(0,r.getInt("restatements"))
            assertThrows(IllegalStateException::class.java) {
                l.report("shop:a",0,10000,cohort="selected",includeSynthetic=true,maturityWindowMs=1000,knowledgeUntil=5000)
            }
            assertThrows(IllegalStateException::class.java) {
                l.report("shop:a",0,10000,maturityWindowMs=1000,knowledgeUntil=5000)
            }
        }
    }

    @Test fun retryDoesNotOverwriteOriginalOpportunityIngestionTime() {
        open().use { ledger ->
            val first=ledger.opportunity("shop", "retry", "WHATSAPP_INQUIRY", 1000)
            val db=ledger.writableDatabase
            db.execSQL("UPDATE opportunities SET ingested_at=12345 WHERE opportunity_id=?", arrayOf(first))
            assertEquals(first,ledger.opportunity("shop", "retry", "WHATSAPP_INQUIRY", 2000))
            db.rawQuery("SELECT eligible_at, ingested_at FROM opportunities WHERE opportunity_id=?", arrayOf(first)).use { row ->
                assertTrue(row.moveToFirst()); assertEquals(1000L,row.getLong(0)); assertEquals(12345L,row.getLong(1))
                assertFalse(row.moveToNext())
            }
        }
    }

    @Test fun ingestionTimeMigrationPreservesUnknownLegacyRowsAndRecordsNewWrites() {
        val c = context()
        c.openOrCreateDatabase("amara_sales_pilot.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, at INTEGER NOT NULL, scope TEXT NOT NULL, work TEXT NOT NULL, event TEXT NOT NULL, outcome TEXT NOT NULL, fields TEXT NOT NULL)")
            db.execSQL("CREATE TABLE opportunities (opportunity_id TEXT PRIMARY KEY, scope TEXT NOT NULL, work TEXT NOT NULL, workflow TEXT NOT NULL, eligible_at INTEGER NOT NULL, deadline_at INTEGER NOT NULL DEFAULT 0, cohort TEXT NOT NULL DEFAULT '', contract_version TEXT NOT NULL DEFAULT '', synthetic INTEGER NOT NULL DEFAULT 0, created_at INTEGER NOT NULL, build_code INTEGER NOT NULL DEFAULT 0, device_class TEXT NOT NULL DEFAULT '', UNIQUE(scope,work))")
            db.execSQL("CREATE TABLE opportunity_events (event_id TEXT PRIMARY KEY, opportunity_id TEXT NOT NULL, at INTEGER NOT NULL, kind TEXT NOT NULL, outcome TEXT NOT NULL, attempt_id TEXT NOT NULL DEFAULT '', transaction_id TEXT NOT NULL DEFAULT '', certainty TEXT NOT NULL DEFAULT 'UNKNOWN', reason_code TEXT NOT NULL DEFAULT '', evidence_ref TEXT NOT NULL DEFAULT '')")
            db.execSQL("CREATE TABLE opportunity_corrections (correction_id TEXT PRIMARY KEY, opportunity_id TEXT NOT NULL, supersedes_event_id TEXT NOT NULL, at INTEGER NOT NULL, corrected_kind TEXT NOT NULL, corrected_outcome TEXT NOT NULL, reason_code TEXT NOT NULL, reviewer TEXT NOT NULL)")
            db.execSQL("CREATE TABLE quality_reviews (review_id TEXT PRIMARY KEY, opportunity_id TEXT NOT NULL, at INTEGER NOT NULL, rubric_version TEXT NOT NULL, reviewer TEXT NOT NULL, factual_correct INTEGER NOT NULL, relevant INTEGER NOT NULL, language_tone INTEGER NOT NULL, routing_correct INTEGER NOT NULL, critical_defect TEXT NOT NULL DEFAULT '', notes_code TEXT NOT NULL DEFAULT '')")
            db.execSQL("INSERT INTO opportunities(opportunity_id,scope,work,workflow,eligible_at,created_at) VALUES('old','scope','work','WHATSAPP_INQUIRY',100,200)")
            db.execSQL("INSERT INTO opportunity_events(event_id,opportunity_id,at,kind,outcome) VALUES('event','old',300,'UNCERTAIN','UNKNOWN')")
            db.execSQL("INSERT INTO opportunity_corrections VALUES('correction','old','event',400,'FAILED','FAIL','REVIEW','reviewer')")
            db.execSQL("INSERT INTO quality_reviews VALUES('review','old',500,'v1','reviewer',1,1,1,1,'','')")
            db.version = 2
        }
        val before=System.currentTimeMillis()
        SalesPilotLedger(c).use { ledger ->
            for (table in listOf("opportunities", "opportunity_events", "opportunity_corrections", "quality_reviews")) {
                ledger.readableDatabase.rawQuery("SELECT ingested_at FROM $table", null).use { row ->
                    assertTrue(row.moveToFirst()); assertTrue(row.isNull(0))
                }
            }
            val o=ledger.opportunity("shop", "new", "WHATSAPP_INQUIRY", 1000)
            val e=ledger.event(o, "UNCERTAIN", "UNKNOWN", 2000)!!
            assertTrue(ledger.correct(o,e,"FAILED","FAIL","REVIEW","reviewer",3000))
            assertTrue(ledger.review(o,"v1","reviewer",true,true,true,true,at=4000))
            val after=System.currentTimeMillis()
            for (table in listOf("opportunities", "opportunity_events", "opportunity_corrections", "quality_reviews")) {
                ledger.readableDatabase.rawQuery("SELECT ingested_at FROM $table WHERE ingested_at IS NOT NULL", null).use { row ->
                    assertTrue(row.moveToFirst()); assertTrue(row.getLong(0) in before..after); assertFalse(row.moveToNext())
                }
            }
        }
        SalesPilotLedger(c).use { ledger ->
            ledger.readableDatabase.rawQuery("SELECT ingested_at FROM opportunities WHERE opportunity_id='old'", null).use { row ->
                assertTrue(row.moveToFirst()); assertTrue(row.isNull(0))
            }
        }
    }

    @Test fun reportsAlwaysDiscloseUnverifiedHistoricalProvenance() {
        open().use { l ->
            val empty = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            val opportunity = l.opportunity("shop", "provenance", "WHATSAPP_INQUIRY", 1000)
            l.event(opportunity, "VERIFIED", "REPLY_VERIFIED", 2000, certainty = "VERIFIED")
            val populated = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            for (report in listOf(empty, populated)) {
                val provenance = report.getJSONObject("provenance")
                assertEquals("INGESTION_TIME_UNVERIFIED", provenance.getString("status"))
                assertFalse(provenance.getBoolean("historical_reconstruction_verified"))
                assertTrue(provenance.getString("explanation").contains("backdated"))
            }
            assertEquals(0, empty.getInt("total"))
            assertEquals(1, populated.getInt("verified"))
        }
    }

    @Test fun reportsDoNotIncludeOutcomesCorrectionsOrReviewsAfterCutoff() {
        open().use { l ->
            val o = l.opportunity("shop", "cutoff-case", "WHATSAPP_INQUIRY", 1000)
            val original = l.event(o, "UNCERTAIN", "UNKNOWN_OUTCOME", 1500)!!
            l.event(o, "VERIFIED", "REPLY_VERIFIED", 6000, certainty = "VERIFIED")
            l.correct(o, original, "FAILED", "SEND_FAILED", "REVIEW", "reviewer", 7000)
            l.review(o, "rubric-v1", "reviewer", true, true, true, true, at = 8000)
            val early = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            assertEquals(1, early.getInt("uncertain")); assertEquals(0, early.getInt("verified"))
            assertEquals(0, early.getInt("restatements")); assertEquals(0, early.getJSONObject("quality").getInt("reviews"))
            val later = l.report("shop", 0, 9000, maturityWindowMs = 1000)
            assertEquals(1, later.getInt("failed")); assertEquals(1, later.getInt("restatements"))
            assertEquals(1, later.getJSONObject("quality").getInt("reviews"))
            assertEquals(2, l.opportunityEvents(o).size)
        }
    }
    @Test fun eventsAtCutoffAreIncludedButLaterExclusionsAreNot() {
        open().use { l ->
            val o = l.opportunity("shop", "edge-case", "WHATSAPP_INQUIRY", 1000)
            l.event(o, "VERIFIED", "REPLY_VERIFIED", 5000, certainty = "VERIFIED")
            val r = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("verified")); assertEquals(1, r.getInt("matured"))
            val next = l.opportunity("shop", "late-exclusion", "WHATSAPP_INQUIRY", 1000)
            l.event(next, "EXCLUDED", "OPT_OUT", 6000, certainty = "NOT_APPLICABLE", reasonCode = "OPT_OUT")
            val old = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            assertEquals(0, old.getInt("excluded")); assertEquals(1, old.getInt("pending"))
        }
    }

    @Test fun backdatedCorrectionCannotCreateOutcomeBeforeOrAfterItsOriginal() {
        open().use { l ->
            val o = l.opportunity("shop", "backdated", "WHATSAPP_INQUIRY", 1000)
            val original = l.event(o, "UNCERTAIN", "UNKNOWN_OUTCOME", 6000)!!
            assertTrue(l.correct(o, original, "VERIFIED", "REPLY_VERIFIED", "REVIEW", "reviewer", 4000))
            val early = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            assertEquals(1, early.getInt("pending")); assertEquals(0, early.getInt("verified"))
            val later = l.report("shop", 0, 9000, maturityWindowMs = 1000)
            assertEquals(1, later.getInt("uncertain")); assertEquals(0, later.getInt("verified"))
        }
    }

    @Test fun retriesShareOneOpportunityAndCannotInflateSuccess() {
        open().use { l ->
            val o = l.opportunity("shop:7", "wa-inbound:one", "WHATSAPP_INQUIRY", 1000, cohort = "whatsapp_inquiry")
            l.event(o, "ELIGIBLE", "INBOUND_ELIGIBLE", 1000)
            l.event(o, "ADMITTED", "QUEUED", 1100)
            repeat(3) { l.event(o, "ATTEMPTED", "SEND_ATTEMPT", 2000L + it, attemptId = "a$it") }
            l.event(o, "DISPATCHED", "SEND_VERIFIED", 3000, certainty = "VERIFIED")
            l.event(o, "VERIFIED", "REPLY_VERIFIED", 3100, certainty = "VERIFIED")
            val r = l.report("shop:7", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("total"))
            assertEquals(1, r.getInt("eligible"))
            assertEquals(1, r.getInt("attempted"))
            assertEquals(1, r.getInt("dispatched"))
            assertEquals(1, r.getInt("verified"))
            assertEquals(0, r.getInt("pending"))
        }
    }

    @Test fun repeatedIdenticalEventIsRetainedOnce() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            assertNotNull(l.event(o, "VERIFIED", "REPLY_VERIFIED", 2000, certainty = "VERIFIED"))
            assertNull(l.event(o, "VERIFIED", "REPLY_VERIFIED", 3000, certainty = "VERIFIED"))
            assertEquals(1, l.opportunityEvents(o).size)
        }
    }

    @Test fun lateCorrectionAppendsAndRestatesWithoutDeletingOriginal() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            val verified = l.event(o, "VERIFIED", "REPLY_VERIFIED", 2000, certainty = "VERIFIED")!!
            assertTrue(l.correct(o, verified, "FAILED", "SEND_FAILED", "ROOT_CAUSE", "reviewer1", at = 4000))
            val r = l.report("shop", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("failed"))
            assertEquals(0, r.getInt("verified"))
            assertEquals(1, r.getInt("restatements"))
            assertEquals(1, l.opportunityEvents(o).size)
            assertEquals("VERIFIED", l.opportunityEvents(o).single().getString("kind"))
            assertFalse(l.correct(o, "missing-event", "FAILED", "SEND_FAILED", "ROOT_CAUSE", "reviewer1", at = 4000))
        }
    }

    @Test fun latestCorrectionOfOneOriginalCannotLeaveAStaleVerifiedDispatch() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            val original = l.event(o, "BLOCKED", "PAUSED", 1100)!!
            l.correct(o, original, "VERIFIED", "REPLY_VERIFIED", "REVIEW", "reviewer", 2000)
            l.correct(o, original, "FAILED", "WRONG_RECIPIENT", "REVIEW", "reviewer", 3000)
            val r = l.report("shop", 0, 10000, maturityWindowMs = 1000)
            assertEquals(0, r.getInt("verified"))
            assertEquals(0, r.getInt("dispatched"))
            assertEquals(1, r.getInt("failed"))
            assertEquals(2, r.getInt("restatements"))
            assertEquals("BLOCKED", l.opportunityEvents(o).single().getString("kind"))
        }
    }

    @Test fun equalTimestampCorrectionsUseLatestInsertionAndKeepOtherOriginals() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            val original = l.event(o, "VERIFIED", "REPLY_VERIFIED", 1100)!!
            val blocked = l.event(o, "BLOCKED", "PAUSED", 1200)!!
            l.correct(o, original, "FAILED", "SEND_FAILED", "REVIEW", "reviewer", 2000)
            l.correct(o, original, "VERIFIED", "REPLY_VERIFIED", "REVIEW", "reviewer", 2000)
            l.correct(o, blocked, "OWNER_HANDLED", "OWNER_REPLIED", "REVIEW", "reviewer", 2000)
            val r = l.report("shop", 0, 10000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("verified"))
            assertEquals(0, r.getInt("failed"))
            assertEquals(0, r.getInt("blocked"))
            assertEquals(1, r.getInt("owner_handled"))
            assertEquals(3, r.getInt("restatements"))
            assertEquals(2, l.opportunityEvents(o).size)
        }
    }

    @Test fun repeatedQualityReviewsAreOneSampleWithLatestLabel() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            repeat(5) { l.review(o, "rubric-v1", "reviewer", true, true, true, true, at = 2000) }
            l.review(o, "rubric-v1", "reviewer", false, true, true, true, at = 2000)
            val q = l.report("shop", 0, 10000, maturityWindowMs = 1000).getJSONObject("quality")
            assertEquals(1, q.getInt("reviews"))
            assertEquals(6, q.getInt("review_records"))
            assertEquals(0, q.getInt("correct"))
            assertEquals(1, q.getInt("incorrect"))
            assertEquals(0, q.getInt("critical_defects"))
            assertEquals(SalesPilotLedger.wilson(0, 1)[1], q.getJSONObject("interval").getDouble("high"), 0.000001)
        }
    }

    @Test fun backdatedQualityReviewCannotReplaceLatestCriticalLabel() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            l.review(o, "rubric-v1", "reviewer", true, true, true, true, criticalDefect = "WRONG_PRICE", at = 3000)
            l.review(o, "rubric-v1", "reviewer", true, true, true, true, at = 2000)
            val q = l.report("shop", 0, 10000, maturityWindowMs = 1000).getJSONObject("quality")
            assertEquals(1, q.getInt("reviews"))
            assertEquals(0, q.getInt("correct"))
            assertEquals(1, q.getInt("critical_defects"))
        }
    }

    @Test fun documentedExclusionsRemainVisibleAndUndocumentedOnesAreRejected() {
        open().use { l ->
            val o = l.opportunity("shop", "spam-work", "WHATSAPP_INQUIRY", 1000)
            l.event(o, "ELIGIBLE", "INBOUND_ELIGIBLE", 1000)
            assertTrue(l.exclude(o, "SPAM", at = 2000))
            val r = l.report("shop", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("total"))
            assertEquals(1, r.getInt("excluded"))
            assertEquals(0, r.getInt("eligible"))
            try {
                l.exclude(o, "CUSTOMER_SAID_IT_WAS_SPAM")
                fail("free-form exclusion reason must be rejected")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun missingObservationIsVisibleAndNeverBecomesSuccess() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000, deadlineAt = 2000)
            l.event(o, "ELIGIBLE", "INBOUND_ELIGIBLE", 1000)
            val r = l.report("shop", 0, 5000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("matured"))
            assertEquals(1, r.getInt("pending"))
            assertEquals(1, r.getInt("missing_observation"))
            assertEquals(0, r.getInt("verified"))
        }
    }

    @Test fun immatureCohortIsReportedSeparately() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000, deadlineAt = 50_000)
            l.event(o, "ELIGIBLE", "INBOUND_ELIGIBLE", 1000)
            val r = l.report("shop", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("total"))
            assertEquals(1, r.getInt("immature"))
            assertEquals(0, r.getInt("matured"))
            assertEquals(0, r.getInt("verified"))
        }
    }

    @Test fun syntheticFixturesNeverEnterDefaultPilotAggregates() {
        open().use { l ->
            l.opportunity("shop", "real", "WHATSAPP_INQUIRY", 1000)
            l.opportunity("shop", "fixture", "WHATSAPP_INQUIRY", 1000, synthetic = true)
            assertEquals(1, l.report("shop", 0, 10_000, maturityWindowMs = 1000).getInt("total"))
            val all = l.report("shop", 0, 10_000, includeSynthetic = true, maturityWindowMs = 1000)
            assertEquals(2, all.getInt("total"))
            assertEquals(1, all.getInt("synthetic_records"))
        }
    }

    @Test fun qualityReviewsUseWilsonIntervalAndCriticalDefectsAlwaysFail() {
        open().use { l ->
            repeat(10) { i ->
                val o = l.opportunity("shop", "work-$i", "WHATSAPP_INQUIRY", 1000)
                l.event(o, "VERIFIED", "REPLY_VERIFIED", 2000, certainty = "VERIFIED")
                if (i == 9) l.review(o, "rubric-v1", "reviewer$i", true, true, true, false, criticalDefect = "WRONG_PRICE", at = 4000)
                else l.review(o, "rubric-v1", "reviewer$i", true, true, true, true, at = 4000)
            }
            val q = l.report("shop", 0, 10_000, maturityWindowMs = 1000).getJSONObject("quality")
            assertEquals(10, q.getInt("reviews"))
            assertEquals(9, q.getInt("correct"))
            assertEquals(1, q.getInt("critical_defects"))
            val low = q.getJSONObject("interval").getDouble("low")
            val high = q.getJSONObject("interval").getDouble("high")
            assertTrue("expected $low < 0.9", low < 0.9)
            assertTrue("expected $high < 1.0", high < 1.0)
            assertTrue(low < 0.9 && high > 0.9)
        }
    }

    @Test fun latencyUsesNearestRankP50AndP95() {
        open().use { l ->
            listOf(1000L, 2000L, 3000L).forEachIndexed { i, duration ->
                val o = l.opportunity("shop", "work-$i", "WHATSAPP_INQUIRY", 1000)
                l.event(o, "VERIFIED", "REPLY_VERIFIED", 1000 + duration, certainty = "VERIFIED")
            }
            val latency = l.report("shop", 0, 10_000, maturityWindowMs = 1000).getJSONObject("latency")
            assertEquals(3, latency.getInt("n"))
            assertEquals(2000L, latency.getLong("p50_ms"))
            assertEquals(3000L, latency.getLong("p95_ms"))
        }
    }

    @Test fun sameWorkKeyInTwoBusinessesStaysIsolated() {
        open().use { l ->
            l.opportunity("shop:a", "same-work", "WHATSAPP_INQUIRY", 1000)
            l.opportunity("shop:b", "same-work", "WHATSAPP_INQUIRY", 1000)
            assertEquals(1, l.report("shop:a", 0, 10_000, maturityWindowMs = 1000).getInt("total"))
            assertEquals(1, l.report("shop:b", 0, 10_000, maturityWindowMs = 1000).getInt("total"))
            assertEquals(0, l.report("shop:c", 0, 10_000, maturityWindowMs = 1000).getInt("total"))
        }
    }

    @Test fun versionOneDatabaseMigratesWithoutLosingEvents() {
        val c = context()
        c.openOrCreateDatabase("amara_sales_pilot.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE events (id TEXT PRIMARY KEY, at INTEGER NOT NULL, scope TEXT NOT NULL, work TEXT NOT NULL, event TEXT NOT NULL, outcome TEXT NOT NULL, fields TEXT NOT NULL)")
            db.execSQL("INSERT INTO events VALUES('old',1000,'scope','work','reply','reply_sent','{\"outcome\":\"reply_sent\",\"attempt\":0,\"kind\":\"\",\"reason_code\":\"\"}')")
            db.version = 1
        }
        SalesPilotLedger(c).use { l ->
            val o = l.opportunity("shop", "new-work", "WHATSAPP_INQUIRY", 2000)
            assertNotNull(l.event(o, "VERIFIED", "REPLY_VERIFIED", 3000, certainty = "VERIFIED"))
            l.readableDatabase.rawQuery("SELECT COUNT(*) FROM events", null).use {
                it.moveToFirst()
                assertEquals(1, it.getInt(0))
            }
        }
    }

    @Test fun freeFormTextCannotBecomeMeasurementCode() {
        open().use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            try {
                l.event(o, "VERIFIED", "Customer said the price was wrong")
                fail("free-form outcome must be rejected")
            } catch (_: IllegalArgumentException) {
            }
            try {
                l.review(o, "rubric-v1", "reviewer", true, true, true, true, notesCode = "customer said secret")
                fail("free-form notes must be rejected")
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test fun coverageLifecycleOpensOneOpportunityAtOriginalInboundTime() {
        val c = context()
        val key = "shop:7:client"
        ClientInquiryCoverage(c).use { it.observed(key, "shop:7", "inbound-1", 1000, 1000) }
        SalesPilotLedger(c).use { l ->
            val r = l.report("shop:7", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("total"))
            assertEquals(1, r.getInt("missing_observation"))
            assertEquals(0, r.getInt("verified"))
        }
        ClientInquiryCoverage(c).use { it.answered(key, "Hello", 2000, source = "inbound-1") }
        SalesPilotLedger(c).use { l ->
            val r = l.report("shop:7", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("verified"))
            assertEquals(0, r.getInt("missing_observation"))
            assertEquals(1000L, r.getJSONObject("latency").getLong("p50_ms"))
        }
        ClientInquiryCoverage(c).use { it.awaitOwner(key, "Hello", "inbound-1", 3000) }
        ClientInquiryCoverage(c).use { it.stop(key, "OWNER_HANDLED", 4000) }
        ClientInquiryCoverage(c).use { it.hold(key, 5000) }
        SalesPilotLedger(c).use { l ->
            val r = l.report("shop:7", 0, 10_000, maturityWindowMs = 1000)
            assertEquals(1, r.getInt("handoff_pending"))
            assertEquals(1, r.getInt("owner_handled"))
            assertEquals(1, r.getInt("blocked"))
            assertEquals(1, r.getInt("verified"))
            assertEquals(1, r.getInt("total"))
        }
    }

    @Test fun restartKeepsTheSameOpportunityAndReport() {
        val c = context()
        SalesPilotLedger(c).use { l ->
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 1000)
            l.event(o, "VERIFIED", "REPLY_VERIFIED", 2000, certainty = "VERIFIED")
        }
        SalesPilotLedger(c).use { l ->
            assertEquals(1, l.report("shop", 0, 10_000, maturityWindowMs = 1000).getInt("verified"))
            val o = l.opportunity("shop", "work", "WHATSAPP_INQUIRY", 9999)
            assertEquals("eligible time must not be overwritten", 1000, l.opportunityById(o)!!.getLong("eligible_at"))
        }
    }
}
