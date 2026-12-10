package co.sanaa.agent.core.shorts

import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.Domain
import co.sanaa.agent.core.work.RiskTier
import co.sanaa.agent.core.work.WorkItem
import co.sanaa.agent.core.work.WorkKind
import co.sanaa.agent.core.work.WorkQueue
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class YouTubeWorkParkingTest {
    @Test fun policyParkingKeepsQueuedYoutubeRowsNamedAndCannotBeRequeued() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        context.deleteDatabase("amara_work_queue.db")
        try { WorkQueue(context).use { queue ->
            fun item(key:String,kind:WorkKind,domain:Domain)=WorkItem(key,domain,kind,
                JSONObject().put("youtube_channel","@soko24-co").put("shop_scope","1:2"),1.0,
                urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30,riskTier=RiskTier.MEDIUM)
            queue.offer(item("youtube-one",WorkKind.YOUTUBE_SHORT_PUBLISH,Domain.YOUTUBE))
            queue.offer(item("youtube-two",WorkKind.YOUTUBE_SHORT_PUBLISH,Domain.YOUTUBE))
            queue.offer(item("tiktok-one",WorkKind.TIKTOK_POST_PUBLISH,Domain.TIKTOK))
            assertEquals(2,queue.parkPendingYouTubePolicy())
            queue.requeue("youtube-one",0,1)
            assertEquals(1,queue.pendingCount())
            assertEquals(2,(queue.dashboard()["counts"] as Map<*,*>)["BLOCKED_POLICY"])
        } } finally { context.deleteDatabase("amara_work_queue.db") }
    }
}
