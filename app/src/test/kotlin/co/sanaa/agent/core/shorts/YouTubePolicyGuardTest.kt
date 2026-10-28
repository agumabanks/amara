package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.work.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubePolicyGuardTest {
    private lateinit var context: Context
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("youtube_policy_v1",0).edit().clear().commit()
        context.deleteDatabase("amara_work_queue.db");context.deleteDatabase("shorts_queue.db")
    }
    private val codec=object: SecretCodec {
        override fun encrypt(alias:String,plaintext:CharArray)="opaque-encrypted-fixture" to "iv"
        override fun decrypt(alias:String,blob:String,iv:String)=error("not used")
        override fun deleteAlias(alias:String)=Unit
    }
    @Test fun warningsAndRestrictionsAreDetectedWithoutMatchingOrdinaryCopy() {
        for(text in listOf("Community Guidelines WARNING", "Your video was removed", "Harmful or dangerous content",
            "1 active strike", "Uploading is restricted", "Appeal this decision", "Policy training")) assertTrue(text,YouTubePolicyGuard.detected(text))
        for(text in listOf("Bowling: a strike every time", "Community Guidelines", "Upload Short", "Aprons for training staff"))
            assertFalse(text,YouTubePolicyGuard.detected(text))
    }
    @Test fun unknownStateFailsClosedAndLatchSurvivesProcessLocalReset() {
        val store=YouTubePolicyStore(context,codec,AtomicBoolean(false))
        assertEquals(YouTubePolicyStore.State.UNKNOWN,store.state())
        assertTrue(store.latch("Private exact notice text"))
        val reopened=YouTubePolicyStore(context,codec,AtomicBoolean(false))
        assertEquals(YouTubePolicyStore.State.DETECTED,reopened.state())
        assertFalse(context.getSharedPreferences("youtube_policy_v1",0).all.toString().contains("Private exact notice text"))
    }
    @Test fun ownerOnlyControlsAndBlindCoordinatesAreNeverAllowed() {
        for(label in listOf("Appeal", "Take action", "Start policy training", "Dismiss", "Clear notice")) {
            assertFalse(label,YouTubePolicyGuard.canMutate("com.google.android.youtube",YouTubePolicyStore.State.OWNER_REVIEWED,label))
        }
        assertFalse(YouTubePolicyGuard.canMutate("com.google.android.youtube",YouTubePolicyStore.State.UNKNOWN,"Next"))
        assertFalse(YouTubePolicyGuard.canMutate("com.google.android.youtube",YouTubePolicyStore.State.DETECTED,"Next"))
        assertFalse(YouTubePolicyGuard.canMutate("com.google.android.youtube",YouTubePolicyStore.State.OWNER_REVIEWED,positional=true))
        assertTrue(YouTubePolicyGuard.canMutate("com.google.android.youtube",YouTubePolicyStore.State.OWNER_REVIEWED,"Next"))
        assertTrue(YouTubePolicyGuard.canMutate("com.whatsapp",YouTubePolicyStore.State.DETECTED,"Next"))
    }
    @Test fun reviewedStateStillCannotAcknowledgeOrCloseNoticesInEitherYouTubeApp() {
        val labels = listOf("OK", "Okay", "Got it", "Close", "Not now", "Understood", "Skip",
            "I understand", "Acknowledge", " D’accord ", "Compris", "J’ai compris", "Fermer",
            "Pas maintenant", "Plus tard", "Passer", "Faire appel", "Commencer la formation",
            "Ignorer", "Effacer l’avis", "  GOT   IT!  ", "ＯＫ", "Close, button", "Fermer, bouton",
            "D’ÁCCORD", "Start policy training, button", "Take action")
        for (pkg in YouTubePolicyGuard.PACKAGES) for (label in labels) {
            assertFalse("$pkg: $label", YouTubePolicyGuard.canMutate(pkg,
                YouTubePolicyStore.State.OWNER_REVIEWED, label))
        }
    }
    @Test fun acknowledgementRestrictionDoesNotGrantOtherStatesOrChangeOtherApps() {
        for (pkg in YouTubePolicyGuard.PACKAGES) {
            for (state in listOf(YouTubePolicyStore.State.UNKNOWN, YouTubePolicyStore.State.DETECTED))
                for (label in listOf("Next", "Publish", "Close", "OK"))
                    assertFalse("$pkg $state $label", YouTubePolicyGuard.canMutate(pkg, state, label))
            for (label in listOf("Next", "Upload Short", "Choose music", "Marketing tips", "Closed captions"))
                assertTrue(label, YouTubePolicyGuard.canMutate(pkg, YouTubePolicyStore.State.OWNER_REVIEWED, label))
            assertFalse(YouTubePolicyGuard.canMutate(pkg, YouTubePolicyStore.State.OWNER_REVIEWED, "Next", true))
        }
        for (pkg in listOf("com.whatsapp", "com.zhiliaoapp.musically", "com.twitter.android"))
            for (state in YouTubePolicyStore.State.values())
                for (label in listOf("Close", "OK", "Appeal"))
                    assertTrue("$pkg $state $label", YouTubePolicyGuard.canMutate(pkg, state, label))
    }
    private fun item(key:String,kind:WorkKind,domain:Domain)=WorkItem(key,domain,kind,
        JSONObject().put("caption","Aprons").put("shop_scope","1:2"),100.0,
        urgencyHalfLifeHours=1.0,estimatedScreenSeconds=10)
    @Test fun parkingRetainsYouTubeJobsThroughCompletionRetryCleanupAndReadmission() {
        WorkQueue(context).use { q ->
            val yt=item("yt",WorkKind.YOUTUBE_SHORT_PUBLISH,Domain.YOUTUBE)
            val wa=item("wa",WorkKind.WA_REPLY_INBOUND,Domain.WHATSAPP)
            q.offer(yt);q.offer(wa);assertTrue(q.markInFlight("yt"))
            assertEquals(1,q.parkYouTubePolicy("POLICY_STATE_DETECTED"))
            assertTrue(q.isPolicyParked("yt"))
            q.complete("yt");q.requeue("yt",0,2);q.requireReview(yt,"should not replace policy state")
            q.expireStale(System.currentTimeMillis()+100L*86400000)
            q.offer(yt)
            assertTrue(q.isPolicyParked("yt"))
            assertEquals(0,q.allPending().count { it.kind==WorkKind.YOUTUBE_SHORT_PUBLISH })
            assertEquals("POLICY_STATE_DETECTED",q.boundPayload("yt")!!.getString("policy_block_reason"))
            assertFalse(q.isPolicyParked("wa"))
            assertEquals(1,(q.dashboard()["counts"] as Map<*,*>)["BLOCKED_POLICY"])
        }
    }
    @Test fun shortsSourceCannotBeReturnedToPendingAfterPolicyParking() {
        ShortsQueue(context).use { q ->
            q.offer("source",JSONObject().put("shop_scope","1:2").put("caption","Aprons"))
            q.parkPolicy();q.update("source","PENDING","attempted retry")
            assertNull(q.next());assertTrue(q.summary().contains("blocked_policy"))
            assertNotNull(q.sourcePayload("source"))
        }
    }
}
