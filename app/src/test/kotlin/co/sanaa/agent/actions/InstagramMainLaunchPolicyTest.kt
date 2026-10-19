package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramMainLaunchPolicyTest {
    private val main=InstagramMainLaunchPolicy.Candidate("com.instagram.android","com.instagram.android.activity.MainTabActivity",true,true)
    @Test fun installedMainEntryIsChosenAmongCameraAndIconAliases() {
        assertEquals(main,InstagramMainLaunchPolicy.choose(listOf(main,
            main.copy(activity="com.instagram.android.InternalLauncher"),
            main.copy(activity="com.instagram.android.activity.MainTabActivity.neon"))))
    }
    @Test fun disabledUnexportedAndForeignEntriesCannotBeLaunched() {
        assertNull(InstagramMainLaunchPolicy.choose(listOf(main.copy(enabled=false))))
        assertNull(InstagramMainLaunchPolicy.choose(listOf(main.copy(exported=false))))
        assertNull(InstagramMainLaunchPolicy.choose(listOf(main.copy(packageName="other"))))
        assertNull(InstagramMainLaunchPolicy.choose(emptyList()))
    }
    @Test fun anotherDeclaredScreenCannotStandInForMain() {
        assertNull(InstagramMainLaunchPolicy.choose(listOf(main.copy(activity="com.instagram.mainactivity.LauncherActivity"))))
        assertEquals(main,InstagramMainLaunchPolicy.choose(listOf(main,main)))
    }
}
