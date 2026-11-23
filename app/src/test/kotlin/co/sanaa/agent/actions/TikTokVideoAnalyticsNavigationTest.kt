package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TikTokVideoAnalyticsNavigationTest {
    private val pkg = TikTokSoundSelection.PACKAGE
    private val screen = Bounds(0, 0, 720, 1544)

    private fun node(path: String, parent: String?, id: String, role: String, bounds: Bounds) =
        Node(path, parent, pkg, 5, if (id.isEmpty()) "" else "$pkg:id/$id",
            role, "", "", bounds)

    private val analytics = Frame(pkg, 5, screen, listOf(
        node("0", null, "xju", "android.widget.FrameLayout", screen),
        node("0/0", "0", "x_fold_toolbar", "android.view.ViewGroup", Bounds(0, 0, 720, 181)),
        node("0/1", "0", "ba4", "android.widget.LinearLayout", Bounds(0, 0, 720, 690)),
        node("0/1/0", "0/1", "efl", "android.widget.FrameLayout", Bounds(0, 0, 720, 690)),
    ) + (0..4).map { metric ->
        val left = 78 + 130 * metric
        node("0/1/0/$metric", "0/1/0", "", "android.widget.ImageView", Bounds(left, 559, left + 45, 604))
    })

    @Test fun recognizesTheObservedUnlabelledAnalyticsScreen() {
        assertTrue(TikTokVideoAnalyticsNavigation.isUnreadableAnalytics(analytics))
    }

    @Test fun holdsOtherScreensAndIncompleteOrEditableTrees() {
        val entry = analytics.nodes.last()
        val variants = listOf(
            analytics.copy(packageName = "other.app"),
            analytics.copy(windowId = 99),
            analytics.copy(nodes = analytics.nodes.dropLast(1)),
            analytics.copy(nodes = analytics.nodes.filterNot { it.id.endsWith("/x_fold_toolbar") }),
            analytics.copy(nodes = analytics.nodes.dropLast(1) + entry.copy(editable = true)),
            analytics.copy(nodes = analytics.nodes.dropLast(1) + entry.copy(text = "Save draft")),
        )
        variants.forEach { assertFalse(TikTokVideoAnalyticsNavigation.isUnreadableAnalytics(it)) }
    }
}
