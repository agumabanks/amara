package co.sanaa.agent.actions

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay

internal class YouTubeChannelReader(private val context: Context, private val actions: AccessibilityActions) {
    suspend fun read(): String {
        val policyGuard = co.sanaa.agent.core.shorts.YouTubePolicyGuard(context)
        check(policyGuard.observe(actions) != co.sanaa.agent.core.shorts.YouTubePolicyStore.State.DETECTED) {
            "YouTube reported an upload restriction; resolve it in Studio before changing the saved channel"
        }
        check(context.packageManager.getLaunchIntentForPackage(ShortsDeviceSurface.PACKAGE) != null) { "YouTube is not installed" }
        // The launcher intent can resume a stale Shorts editor from YouTube's task.
        // Opening the canonical home URL preserves drafts while reliably exposing
        // the bottom navigation from which we can reach the signed-in owner page.
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")).apply {
            setPackage(ShortsDeviceSurface.PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        check(actions.waitForForegroundPackage(ShortsDeviceSurface.PACKAGE, 15_000) != null) { "Open YouTube and sign in first" }
        val ocr = LocalScreenText(actions)
        var openedYou = false
        var candidate: String? = null
        repeat(20) {
            val frame = actions.snapshot()
            check(frame.packageName.isBlank() || frame.packageName == ShortsDeviceSurface.PACKAGE) { "Channel detection interrupted; destination unchanged" }
            if (frame.packageName == ShortsDeviceSurface.PACKAGE) {
                check(policyGuard.observe(actions) != co.sanaa.agent.core.shorts.YouTubePolicyStore.State.DETECTED) {
                    "YouTube reported an upload restriction; channel detection stopped and the saved destination is unchanged"
                }
                val labels = (frame.visibleText + ocr.read(ShortsDeviceSurface.PACKAGE).map { it.text })
                    .flatMap { it.lines() }.map(String::trim).distinct()
                check(labels.none { it in setOf("Add details", "Upload Short", "Exit editor") }) { "Close the unfinished YouTube editor, then detect the channel again" }
                if (openedYou) {
                    val observed = YouTubeChannelIdentity.fromOwnerSurface(labels)
                    if (observed != null && observed == candidate) return observed
                    candidate = observed
                } else if ("You" in labels && actions.clickExactLabel("You")) {
                    openedYou = true
                }
            }
            delay(700)
        }
        error("Could not read one signed-in YouTube handle. Open the You tab and try again; destination unchanged")
    }
}
