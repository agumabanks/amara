package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.CreativeQualityHold
import org.json.JSONObject
import java.io.File

/** Current configuration and receipt evidence used by both posting and the owner panel. */
internal object ShortsManagement {
    fun hasBlockingReceipt(context: Context, memory: AmaraMemory, channel: String): Boolean {
        val claims = File(context.filesDir, "youtube-shared-claims").listFiles().orEmpty()
            .mapNotNull { file -> runCatching { JSONObject(file.readText()) }.getOrNull() }
        return YouTubeReceiptReconciliation(context).use { receipts ->
            YouTubeIsolationPolicy.channelHeld(
                memory.unresolvedSideEffectTransactions(CapabilityIds.POST_YOUTUBE_SHORT),
                channel, claims, receipts::contains,
            )
        }
    }

    fun read(context: Context, memory: AmaraMemory): Map<String, Any> {
        val settings = ShortsSettings(context)
        val channel = settings.channel
        val policy = YouTubePolicyStore(context)
        val installed = context.packageManager.getLaunchIntentForPackage("com.google.android.youtube") != null
        return mapOf(
            "appInstalled" to installed,
            "channel" to channel,
            "reviewExpiresAt" to policy.reviewExpiresAt(),
            "restricted" to (policy.state() == YouTubePolicyStore.State.DETECTED),
            "uploadHeld" to (ShortsMediaPolicy.validHandle(channel) && hasBlockingReceipt(context, memory, channel)),
            "artworkPaused" to CreativeQualityHold(context).active,
            "lastPreparation" to settings.preparationStatus,
            "lastVerifiedAt" to (memory.allSideEffectTransactions().asSequence()
                .filter { it.capability == CapabilityIds.POST_YOUTUBE_SHORT &&
                    it.state == co.sanaa.agent.core.SideEffectState.VERIFIED && it.target.equals(channel, true) }
                .maxOfOrNull { it.updatedAt } ?: 0L),
        )
    }
}
