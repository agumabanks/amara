package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class EvaluationJournalTest {
    @Test fun continuousLoggingResumesAfterManualWindowWithoutExtendingItsFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val journal = EvaluationJournal(context)
        journal.startReleaseObservation()
        prefs.edit().putLong("end", 1).commit()
        journal.record("next_day")
        assertTrue(prefs.getLong("end", 0) > System.currentTimeMillis())
        assertTrue(journal.exportObservation()!!.readText().contains("next_day"))
        journal.start()
        val manual = java.io.File(context.filesDir, prefs.getString("file", null)!!)
        val original = manual.readBytes()
        prefs.edit().putLong("end", 1).commit()
        journal.record("past_manual_deadline")
        assertArrayEquals(original, manual.readBytes())
        assertNotEquals(manual.name, prefs.getString("file", null))
        assertTrue(journal.exportObservation()!!.readText().contains("past_manual_deadline"))
    }
    @Test fun releaseWindowSurvivesRestartAndExports() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE).edit().clear().commit()
        val journal = EvaluationJournal(context)
        journal.startReleaseObservation()
        val prefs = context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE)
        val start = prefs.getLong("start", 0)
        assertEquals(24 * 3_600_000L, prefs.getLong("end", 0) - start)
        EvaluationJournal(context).startReleaseObservation()
        assertEquals(start, prefs.getLong("start", 0))
        // Simulate a different install identity without resetting the active window.
        prefs.edit().putLong("release_install", -2).commit()
        EvaluationJournal(context).startReleaseObservation()
        assertEquals(start, prefs.getLong("start", 0))
        journal.record("verified_test")
        assertTrue(journal.exportObservation()!!.readText().contains("verified_test"))
    }
    @Test fun sevenDayWindowIsSupportedAndLongerWindowsAreBounded() {
        val journal = EvaluationJournal(ApplicationProvider.getApplicationContext<Context>())
        val week = 7 * 24 * 3_600_000L
        for (duration in listOf(week, Long.MAX_VALUE)) {
            val result = journal.start(duration)
            assertEquals(week, result.getLong("end") - result.getLong("start"))
        }
        val normal = journal.start()
        assertEquals(5 * 3_600_000L, normal.getLong("end") - normal.getLong("start"))
    }
    @Test fun sessionRecoveryProofRejectsNewerBlocksAndMalformedJournal() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val journal=EvaluationJournal(context);journal.start()
        journal.record("policy_deferred","held",org.json.JSONObject().put("reason","Session external action limit reached (3)"))
        assertTrue(journal.sessionLimitDeferrals().containsKey(ContentHashing.hash("held")))
        journal.record("policy_deferred","held",org.json.JSONObject().put("reason","Daily screen budget exhausted (90 min)"))
        assertFalse(journal.sessionLimitDeferrals().containsKey(ContentHashing.hash("held")))
        journal.record("policy_deferred","fresh",org.json.JSONObject().put("reason","Session screen time limit reached (15 min)"))
        journal.record("external_effect","fresh",org.json.JSONObject().put("status","UNCERTAIN"))
        assertTrue(journal.sessionLimitDeferrals().isEmpty())
        journal.record("policy_deferred","candidate",org.json.JSONObject().put("reason","Session external action limit reached (3)"))
        val name=context.getSharedPreferences("evaluation_window",Context.MODE_PRIVATE).getString("file",null)!!
        java.io.File(context.filesDir,name).appendText("invalid-json\n")
        assertTrue(journal.sessionLimitDeferrals().isEmpty())
    }
    @Test fun fullManualSegmentKeepsItsHistoryAndOriginalDeadlineWhileRecordingNewEvidence() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("evaluation_window",Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val journal=EvaluationJournal(context,512)
        val window=journal.start(60_000)
        val original=java.io.File(context.filesDir,prefs.getString("file",null)!!)
        original.appendText(org.json.JSONObject().put("event","retained_fixture").put("fields","x".repeat(600)).toString()+"\n")
        val bytes=original.readBytes()
        journal.record("fresh_delivery_evidence")
        val active=journal.exportObservation()!!
        assertNotEquals(original.name,active.name)
        assertArrayEquals(bytes,original.readBytes())
        assertTrue(active.readText().contains("fresh_delivery_evidence"))
        assertTrue(active.readText().contains("segment_started"))
        assertEquals(window.getLong("start"),prefs.getLong("start",0))
        assertEquals(window.getLong("end"),prefs.getLong("end",0))
        assertFalse(prefs.getBoolean("rolling_release",true))
        assertArrayEquals(bytes,java.io.File(active.parentFile,original.name).readBytes())
    }
    @Test fun releaseCapacityRotationSurvivesRestartWithoutRestartingCoverage() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("evaluation_window",Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val journal=EvaluationJournal(context,512)
        journal.startReleaseObservation()
        val start=prefs.getLong("start",0);val end=prefs.getLong("end",0)
        val installed=prefs.getLong("release_install",0)
        java.io.File(context.filesDir,prefs.getString("file",null)!!).appendText("x".repeat(600))
        EvaluationJournal(context,512).record("after_capacity")
        val segment=prefs.getString("file",null)
        EvaluationJournal(context,512).startReleaseObservation()
        assertEquals(start,prefs.getLong("start",0));assertEquals(end,prefs.getLong("end",0))
        assertEquals(installed,prefs.getLong("release_install",0))
        assertEquals(segment,prefs.getString("file",null))
        assertTrue(prefs.getBoolean("rolling_release",false))
        assertTrue(journal.exportObservation()!!.readText().contains("after_capacity"))
    }
    @Test fun capacityDoesNotExtendAnExpiredOwnerObservation() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val prefs=context.getSharedPreferences("evaluation_window",Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        prefs.edit().clear().commit()
        val journal=EvaluationJournal(context,512);journal.start()
        val segment=prefs.getString("file",null)!!
        val original=java.io.File(context.filesDir,segment);original.appendText("x".repeat(600))
        val bytes=original.readBytes();prefs.edit().putLong("end",1).commit()
        journal.record("past_owner_deadline")
        assertEquals(segment,prefs.getString("file",null));assertEquals(1L,prefs.getLong("end",0))
        assertArrayEquals(bytes,original.readBytes())
    }

    @Test fun sameInstallRestartRestoresContinuousLoggingAfterLegacyManualWindow() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val journal = EvaluationJournal(context)
        journal.startReleaseObservation()
        journal.start(60_000)
        val manual = java.io.File(context.filesDir, prefs.getString("file", null)!!)
        val bytes = manual.readBytes()
        // Reproduce the Oppo: same installed build, expired manually started window.
        prefs.edit().remove("continuous_observation").putLong("end", 1).commit()
        EvaluationJournal(context).startReleaseObservation()
        EvaluationJournal(context).record("unattended_recovery")
        assertArrayEquals(bytes, manual.readBytes())
        assertTrue(journal.exportObservation()!!.readText().contains("unattended_recovery"))
        assertTrue(prefs.getBoolean("rolling_release", false))
    }

    @Test fun exportReportsStaleCoverageAndPreservesEventFileTimestamp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("evaluation_window", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val journal = EvaluationJournal(context)
        journal.start(60_000)
        val source = java.io.File(context.filesDir, prefs.getString("file", null)!!)
        assertTrue(source.setLastModified(1_000L))
        prefs.edit().putLong("end", 1L).commit()
        val exported = journal.exportObservation()!!
        val status = org.json.JSONObject(java.io.File(exported.parentFile, "observation-status.json").readText())
        assertEquals(1_000L, status.getLong("last_recorded_at"))
        assertEquals(1_000L, exported.lastModified())
        assertTrue(status.getLong("exported_at") > status.getLong("window_end"))
        assertFalse(status.getBoolean("continuous_observation"))
        assertFalse(status.getBoolean("rolling_release"))
        val bytes = source.readBytes()
        journal.record("expired_manual_only")
        assertArrayEquals(bytes, source.readBytes())
    }

}
