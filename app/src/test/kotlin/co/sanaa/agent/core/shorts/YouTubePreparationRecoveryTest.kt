package co.sanaa.agent.core.shorts

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubePreparationRecoveryTest {
    private fun context()=ApplicationProvider.getApplicationContext<Context>().also {
        it.getSharedPreferences("youtube_preparation_recovery",Context.MODE_PRIVATE).edit().clear().commit()
    }
    @Test fun uncertaintyDispatchAndUnknownStagesNeverAuthorizePreparationRetry() {
        val recovery=YouTubePreparationRecovery(context(),"version"){1000}
        for(stage in listOf("receipt_unconfirmed","dispatch","dispatch:upload_control","unknown","visibility",""))
            assertFalse(stage,recovery.reserve("@shop","1:2",stage))
    }
    @Test fun reservationSurvivesRecreationAndFailureBacksOff() {
        val c=context();var now=1000L;val recovery=YouTubePreparationRecovery(c,"v1"){now}
        assertTrue(recovery.reserve("@shop","1:2","details_channel"))
        assertFalse(YouTubePreparationRecovery(c,"v1"){now}.reserve("@shop","1:2","details_channel"))
        recovery.complete("@shop","1:2","details_channel",false)
        now+=5*60_000;assertFalse(recovery.reserve("@shop","1:2","details_channel"))
        now+=5*60_000;assertTrue(recovery.reserve("@shop","1:2","details_channel"))
        recovery.complete("@shop","1:2","details_channel",false)
        now+=10*60_000;assertFalse(recovery.reserve("@shop","1:2","details_channel"))
    }
    @Test fun successfulRecoveryIsRememberedButStillBounded() {
        val c=context();var now=1000L;val recovery=YouTubePreparationRecovery(c,"v1"){now}
        assertTrue(recovery.reserve("@shop","1:2","import_editor_not_advanced"))
        recovery.complete("@shop","1:2","import_editor_not_advanced",true)
        assertFalse(recovery.reserve("@shop","1:2","import_editor_not_advanced"))
        now+=5*60_000;assertTrue(recovery.reserve("@shop","1:2","import_editor_not_advanced"))
    }
    @Test fun recoveryLearningIsScopedToAccountShopAndAppVersion() {
        val c=context();val recovery=YouTubePreparationRecovery(c,"v1"){1000}
        assertTrue(recovery.reserve("@shop","1:2","details_channel"))
        assertTrue(recovery.reserve("@other","1:2","details_channel"))
        assertTrue(recovery.reserve("@shop","2:1","details_channel"))
        assertTrue(YouTubePreparationRecovery(c,"v2"){1000}.reserve("@shop","1:2","details_channel"))
    }
    @Test fun storedHistoryIsBoundedAndContainsNoCaptionOrBuyerData() {
        val c=context();val recovery=YouTubePreparationRecovery(c,"v1"){1000}
        repeat(100){assertTrue(recovery.reserve("@shop","$it:1","details_channel"))}
        val prefs=c.getSharedPreferences("youtube_preparation_recovery",Context.MODE_PRIVATE)
        assertEquals(64,prefs.all.size)
        assertTrue(prefs.all.keys.all { it.matches(Regex("[a-f0-9]{64}")) })
        assertFalse(prefs.all.values.joinToString().contains("@shop"))
    }
}
