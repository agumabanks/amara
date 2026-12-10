package co.sanaa.agent.core.instagram
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk=[28])
class InstagramPreparationRetryClockTest {
    @Test fun cooldownSurvivesRestartAndIsScopedToExactCreative() {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        c.getSharedPreferences("instagram_preparation_retry",0).edit().clear().commit()
        InstagramPreparationRetryClock(c).failed("instagram:account:shop:creative",1000)
        val restarted=InstagramPreparationRetryClock(c)
        assertEquals(1000+InstagramPreparationRetryClock.COOLDOWN_MS,restarted.eligibleAt("instagram:account:shop:creative"))
        assertEquals(0L,restarted.eligibleAt("instagram:other:shop:creative"))
        assertEquals(1000+InstagramPreparationRetryClock.COOLDOWN_MS,restarted.channelEligibleAt("account","shop"))
        assertEquals(0L,restarted.channelEligibleAt("other","shop"))
        restarted.failed("instagram:account:shop:creative",2000)
        assertEquals(2000+InstagramPreparationRetryClock.COOLDOWN_MS,restarted.eligibleAt("instagram:account:shop:creative"))
    }
    @Test fun newBuildCanReconsiderOldPreparationWithoutDeletingItsTimer() {
        val c=ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs=c.getSharedPreferences("instagram_preparation_retry",0)
        prefs.edit().clear().putLong("channel:instagram:account:shop",100_000)
            .putInt("build:channel:instagram:account:shop",co.sanaa.agent.BuildConfig.VERSION_CODE-1).commit()
        assertEquals(0L,InstagramPreparationRetryClock(c).channelEligibleAt("account","shop"))
        assertEquals(100_000L,prefs.getLong("channel:instagram:account:shop",0))
        InstagramPreparationRetryClock(c).failed("instagram:account:shop:creative",1000)
        assertEquals(1000+InstagramPreparationRetryClock.COOLDOWN_MS,InstagramPreparationRetryClock(c).channelEligibleAt("account","shop"))
    }
}
