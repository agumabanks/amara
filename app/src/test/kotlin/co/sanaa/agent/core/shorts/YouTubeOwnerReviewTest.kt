package co.sanaa.agent.core.shorts

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.owner.OwnerActionChallenge
import co.sanaa.agent.core.work.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class YouTubeOwnerReviewTest {
    private lateinit var context: Context
    private lateinit var store: YouTubePolicyStore
    private val codec = object : SecretCodec {
        override fun encrypt(alias: String, plaintext: CharArray) = "synthetic" to "iv"
        override fun decrypt(alias: String, blob: String, iv: String) = "synthetic policy evidence".toCharArray()
        override fun deleteAlias(alias: String) = Unit
    }

    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("youtube_policy_v1", 0).edit().clear().commit()
        context.getSharedPreferences("youtube_shorts", 0).edit().clear().commit()
        ShortsSettings(context).set("youtubeChannel", "@synthetic_channel")
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("shorts_queue.db")
        store = YouTubePolicyStore(context, codec, AtomicBoolean(false))
    }

    private fun authorized(request: OwnerActionChallenge.Request = store.reviewRequest()) =
        OwnerActionChallenge.Outcome.Authorized(request)

    @Test fun explicitReviewIsChannelBoundExpiresAndSurvivesRecreation() {
        store.recordOwnerReview(authorized(), 1000)
        assertEquals(YouTubePolicyStore.State.OWNER_REVIEWED, store.state(1000))
        assertEquals(YouTubePolicyStore.State.UNKNOWN, store.state(999))
        assertEquals(YouTubePolicyStore.State.UNKNOWN, store.state(1000 + YouTubePolicyStore.REVIEW_VALIDITY_MS))
        assertEquals(YouTubePolicyStore.State.OWNER_REVIEWED,
            YouTubePolicyStore(context, codec, AtomicBoolean(false)).state(1001))
        ShortsSettings(context).set("youtubeChannel", "@other_channel")
        assertEquals(YouTubePolicyStore.State.UNKNOWN, store.state(1001))
    }

    @Test fun deniedWrongPurposeChangedChannelAndReplayedAuthorizationsCannotReleaseTheHold() {
        val pending = store.reviewRequest()
        assertTrue(runCatching { store.recordOwnerReview(OwnerActionChallenge.Outcome.Denied("cancelled"), 1000) }.isFailure)
        assertTrue(runCatching { store.recordOwnerReview(authorized(pending.copy(
            purpose = OwnerActionChallenge.Purpose.READ_YOUTUBE_POLICY_EVIDENCE)), 1000) }.isFailure)
        ShortsSettings(context).set("youtubeChannel", "@other_channel")
        assertTrue(runCatching { store.recordOwnerReview(authorized(pending), 1000) }.isFailure)
        val current = authorized()
        store.recordOwnerReview(current, 1000)
        assertTrue(runCatching { store.recordOwnerReview(current, 1001) }.isFailure)
    }

    @Test fun newlyDetectedNoticeInvalidatesBothAnActiveReviewAndAPendingConfirmation() {
        store.recordOwnerReview(authorized(), 1000)
        val pending = authorized()
        store.latch("Synthetic upload restriction")
        assertEquals(YouTubePolicyStore.State.DETECTED, store.state(1001))
        assertTrue(runCatching { store.recordOwnerReview(pending, 1001) }.isFailure)
        val afterFirstNotice = authorized()
        store.latch("Synthetic upload restriction")
        assertTrue(runCatching { store.recordOwnerReview(afterFirstNotice, 1001) }.isFailure)
    }

    @Test fun completingReviewRetainsEvidenceAndNeverUnparksExistingUploads() {
        store.latch("Synthetic upload restriction")
        val fingerprint = store.evidence().fingerprint
        WorkQueue(context).use { queue ->
            val item = WorkItem("synthetic-old-upload", Domain.YOUTUBE, WorkKind.YOUTUBE_SHORT_PUBLISH,
                JSONObject(), 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60)
            queue.offer(item)
            queue.parkYouTubePolicy("POLICY_STATE_DETECTED")
            ShortsQueue(context).use { shorts ->
                shorts.offer("synthetic-source", JSONObject().put("shop_scope", "1:2").put("caption", "Synthetic office chair"))
                shorts.parkPolicy()
                store.recordOwnerReview(authorized(), 1000)
                assertEquals(YouTubePolicyStore.State.OWNER_REVIEWED, store.state(1001))
                assertTrue(queue.isPolicyParked(item.dedupeKey))
                assertNull(shorts.next())
                assertNotNull(shorts.sourcePayload("synthetic-source"))
            }
        }
        assertEquals(fingerprint, store.evidence().fingerprint)
    }
}
