package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramMainLaunchPolicyTest {
    @Test fun profileRecoveryOnlyAllowsAnExactHandlePath() {
        assertEquals("https://www.instagram.com/shop.ug_2/", InstagramMainLaunchPolicy.profileUrl("shop.ug_2"))
        for(bad in listOf("",".","..","shop/other","shop?x","shop#x","@shop","shop%2F","a".repeat(31)))
            assertNull(InstagramMainLaunchPolicy.profileUrl(bad))
    }
    @Test fun reorderRetainsExistingModalAndEditor() {
        val flags=InstagramMainLaunchPolicy.flags
        assertEquals(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,flags)
        assertEquals(0,flags and (android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }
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
    @Test fun onlyStableBlankNavigationRecoversOnce() {
        val blank=InstagramBlankNavigation()
        assertFalse(blank.observe(0,7,"profile_tab"))
        assertFalse(blank.observe(4000,7,null))
        assertFalse(blank.observe(5000,7,"profile_tab"))
        assertFalse(blank.observe(9000,8,"profile_tab"))
        assertFalse(blank.observe(13000,8,"feed_tab"))
        assertFalse(blank.observe(16999,8,"feed_tab"))
        assertTrue(blank.observe(17000,8,"feed_tab"))
        assertFalse(blank.observe(22000,8,"feed_tab"))
        assertFalse(blank.observe(26000,8,"direct_tab"))
    }
}
