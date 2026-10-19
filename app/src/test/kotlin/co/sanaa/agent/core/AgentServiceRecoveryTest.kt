package co.sanaa.agent.core
import android.content.Context
import android.app.ActivityManager
import android.content.ComponentName
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class AgentServiceRecoveryTest {
    private lateinit var context: Context
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("owner_power",Context.MODE_PRIVATE).edit().putBoolean("on",true).commit()
        context.getSharedPreferences("agent_ui",Context.MODE_PRIVATE).edit().putBoolean("setup_complete",true).commit()
        Shadows.shadowOf(context as android.app.Application).clearStartedServices()
    }
    @Test fun missingForegroundHostIsRestoredWithoutConstructingBusinessRuntime() {
        assertTrue(AgentServiceRecovery.ensure(context))
        val intent=Shadows.shadowOf(context as android.app.Application).nextStartedService
        assertEquals("co.sanaa.agent.services.AgentService",intent.component!!.className)
    }
    @Test fun persistedOwnerOffPreventsAnUpgradeOrResumeFromStartingTheHost() {
        context.getSharedPreferences("owner_power",Context.MODE_PRIVATE).edit().putBoolean("on",false).commit()
        assertFalse(AgentServiceRecovery.ensure(context))
        assertNull(Shadows.shadowOf(context as android.app.Application).nextStartedService)
    }
    @Test fun incompleteSetupCannotBeBypassedByStartingAService() {
        context.getSharedPreferences("agent_ui",Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(AgentServiceRecovery.ensure(context))
        assertNull(Shadows.shadowOf(context as android.app.Application).nextStartedService)
    }
}
