package co.sanaa.agent.actions

import co.sanaa.agent.core.shorts.ShortsMediaPolicy

/** Read only the owner account surface, never a video author or recommendation. */
internal object YouTubeChannelIdentity {
    fun fromOwnerSurface(labels: List<String>): String? {
        val legacyOwner = labels.any { it.equals("Switch account", true) || it.equals("Switch accounts", true) } &&
            labels.any { it.equals("Google Account", true) || it.equals("Your videos", true) }
        val currentOwner = listOf("Accounts", "View channel", "Your videos").all { expected ->
            labels.any { it.equals(expected, true) }
        }
        val managedChannel = listOf("Analytics", "Edit channel").all { expected ->
            labels.any { it.equals(expected, true) }
        }
        if (!legacyOwner && !currentOwner && !managedChannel) return null
        return labels.map(String::trim).filter { ShortsMediaPolicy.validHandle(it) }
            .distinctBy { it.lowercase() }.singleOrNull()
    }
}
