package co.sanaa.agent.actions

import android.view.accessibility.AccessibilityNodeInfo
import co.sanaa.agent.core.shorts.YouTubePolicyGuard

/** Validate the selected control, rather than trusting its requested text or resource ID. */
internal object YouTubeControlClickGuard {
    fun click(packageName: String, windowId: Int, target: AccessibilityNodeInfo,
              stillAllowed: () -> Boolean, action: () -> Boolean): Boolean {
        if (packageName !in YouTubePolicyGuard.PACKAGES) return action()
        val ready = try {
            if (windowId < 0 || !target.refresh() || !target.isClickable || !target.isEnabled || !target.isVisibleToUser) return false
            var count = 0
            val labels = mutableListOf<String>()
            fun inspect(node: AccessibilityNodeInfo, depth: Int): Boolean {
                if (++count > 64 || depth > 8 || node.packageName?.toString() != packageName || node.windowId != windowId)
                    return false
                for (label in listOf(node.text, node.contentDescription)) {
                    if (!label.isNullOrBlank()) {
                        labels += label.toString()
                        if (label.length > 4096 || YouTubePolicyGuard.ownerOnly(label.toString())) return false
                    }
                }
                if (node.childCount > 64) return false
                for (index in 0 until node.childCount)
                    if (!inspect(node.getChild(index) ?: return false, depth + 1)) return false
                return true
            }
            inspect(target, 0) && labels.isNotEmpty() &&
                !YouTubePolicyGuard.ownerOnly(labels.joinToString(" ")) && stillAllowed()
        } catch (_: Exception) { false }
        if (!ready) return false
        // Do not turn a throwing/uncertain action into permission to retry.
        return action()
    }
}
