package co.sanaa.agent.actions

import android.content.Context
import co.sanaa.agent.core.shorts.YouTubeLinkPolicy
import co.sanaa.agent.core.shorts.YouTubePolicyGuard
import co.sanaa.agent.core.work.WorkBlockers

/** Generic editing cannot establish that a field is a description rather than a comment.
 * Classified Shorts metadata uses its own title/description contract instead.
 */
internal class YouTubeTextEntryGuard(private val context: Context) {
    fun write(packageName: String, text: String, action: () -> Boolean): Boolean {
        if (!allowed(packageName, text)) {
            WorkBlockers(context).flag("youtube:unclassified-text-link", "YouTube text entry",
                "LINK_BLOCKED: a URL was blocked in an unclassified YouTube text field.",
                action = "Use the link-free content workflow. No field was changed.", failureClass = "LINK_BLOCKED")
            return false
        }
        return action()
    }
    companion object {
        fun allowed(packageName: String, text: String): Boolean =
            packageName !in YouTubePolicyGuard.PACKAGES || YouTubeLinkPolicy.allowed("", text, false)
    }
}
