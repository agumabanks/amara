package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class) @Config(sdk = [28])
class ScreenWorkAwakeTest {
    @Test fun awakeHoldCoversWorkAndReleasesAfterSuccess() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = ScreenController.withScreenAwake(context, 30_000) {
            assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
            "done"
        }
        assertEquals("done", result)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }
    @Test fun cancellationAndFailureReleaseTheHold() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (failure in listOf(IllegalStateException("failed"), CancellationException("owner stopped"))) {
            try { ScreenController.withScreenAwake(context, 30_000) { throw failure } }
            catch (expected: Exception) { assertSame(failure, expected) }
            assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
        }
    }
}
