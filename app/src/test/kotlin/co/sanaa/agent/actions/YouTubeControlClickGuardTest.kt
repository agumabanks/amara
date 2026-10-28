package co.sanaa.agent.actions

import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import co.sanaa.agent.core.shorts.YouTubePolicyGuard
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class YouTubeControlClickGuardTest {
    private val youtube = "com.google.android.youtube"
    private fun node(label: String = "Next", pkg: String = youtube): AccessibilityNodeInfo =
        AccessibilityNodeInfo.obtain().apply {
            packageName = pkg; text = label; isEnabled = true; isVisibleToUser = true; isClickable = true
            shadowOf(this).setRefreshReturnValue(true)
            val window = AccessibilityWindowInfo.obtain()
            shadowOf(window).setId(7)
            shadowOf(this).setAccessibilityWindowInfo(window)
        }
    private fun child(parent: AccessibilityNodeInfo, child: AccessibilityNodeInfo) {
        shadowOf(parent).addChild(child)
    }
    @Test fun innocentSelectorsCannotAuthorizeForbiddenActualTargets() {
        for (pkg in YouTubePolicyGuard.PACKAGES) for (label in listOf("Take action", "Got it", "Close", "OK", "Start policy training", "Faire appel")) {
            val target = node(label, pkg); var clicks = 0
            assertFalse(YouTubeControlClickGuard.click(pkg, target.windowId, target, { true }) { clicks++; true })
            assertEquals(label, 0, clicks)
        }
    }
    @Test fun clickableAncestorAndSplitChildLabelsCannotHidePolicyControls() {
        for (labels in listOf(listOf("OK"), listOf("Take", "action"), listOf("Start", "policy", "training"))) {
            val target = node(""); labels.forEach { child(target, node(it)) }; var clicks = 0
            assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { clicks++; true })
            assertEquals(0, clicks)
        }
    }
    @Test fun normalLabelledTargetsRequireFreshFinalPermission() {
        val target = node("Upload Short"); var checks = 0; var clicks = 0
        assertTrue(YouTubeControlClickGuard.click(youtube, target.windowId, target, { checks++; true }) { clicks++; true })
        assertEquals(1, checks); assertEquals(1, clicks)
        assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { checks++; false }) { clicks++; true })
        assertEquals(2, checks); assertEquals(1, clicks)
    }
    @Test fun staleInvisibleDisabledUnlabelledOrNonClickableTargetsNeverAct() {
        val targets = listOf(node().apply { shadowOf(this).setRefreshReturnValue(false) },
            node().apply { isVisibleToUser = false }, node().apply { isEnabled = false },
            node(""), node().apply { isClickable = false })
        for (target in targets) {
            var clicks = 0
            assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { clicks++; true })
            assertEquals(0, clicks)
        }
    }
    @Test fun unknownWindowIdentityNeverCallsAction() {
        val target = node(); var clicks = 0
        assertFalse(YouTubeControlClickGuard.click(youtube, -1, target, { true }) { clicks++; true })
        val unknown = AccessibilityNodeInfo.obtain().apply {
            packageName = youtube; text = "Next"; isClickable = true; isEnabled = true; isVisibleToUser = true
            shadowOf(this).setRefreshReturnValue(true)
        }
        assertFalse(YouTubeControlClickGuard.click(youtube, unknown.windowId, unknown, { true }) { clicks++; true })
        assertEquals(0, clicks)
    }
    @Test fun wrongPackageWindowAndCrossPackageChildrenNeverAct() {
        val target = node(); var clicks = 0
        assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId + 1, target, { true }) { clicks++; true })
        assertFalse(YouTubeControlClickGuard.click("com.google.android.apps.youtube.creator", target.windowId, target, { true }) { clicks++; true })
        child(target, node("Next", "com.whatsapp"))
        assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { clicks++; true })
        assertEquals(0, clicks)
    }
    @Test fun oversizedDeepCyclicAndExcessiveLabelTreesNeverAct() {
        val wide = node(); repeat(65) { child(wide, node()) }
        val deep = node(); var current = deep
        repeat(9) { val next = node(); child(current, next); current = next }
        val cycle = node(); child(cycle, cycle)
        for (target in listOf(wide, deep, cycle, node("x".repeat(4097)))) {
            var clicks = 0
            assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { clicks++; true })
            assertEquals(0, clicks)
        }
    }
    @Test fun failingFinalInspectionNeverCallsAction() {
        val target = node(); var clicks = 0
        assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { error("unavailable") }) { clicks++; true })
        assertEquals(0, clicks)
    }
    @Test fun otherAppsRetainExistingActionsWithoutYouTubeInspection() {
        for (pkg in listOf("com.whatsapp", "com.twitter.android", "com.zhiliaoapp.musically")) {
            val target = node("Close", pkg); var clicks = 0
            assertTrue(YouTubeControlClickGuard.click(pkg, target.windowId, target, { error("YouTube-only check") }) { clicks++; true })
            assertEquals(1, clicks)
        }
    }
    @Test fun actionRefusalRemainsRefused() {
        val target = node()
        assertFalse(YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { false })
    }
    @Test(expected=IllegalStateException::class) fun actionExceptionIsNotConvertedIntoSafeRetry() {
        val target = node()
        YouTubeControlClickGuard.click(youtube, target.windowId, target, { true }) { error("possibly dispatched") }
    }
}
