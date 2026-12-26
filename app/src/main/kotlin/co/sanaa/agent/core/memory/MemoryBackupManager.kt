package co.sanaa.agent.core.memory

import co.sanaa.agent.api.BackendSync
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.SecureConfig
import co.sanaa.agent.core.knowledge.LearningLoop

/**
 * Legacy relationship/learning snapshots have no business-bound provenance.
 * Runtime transfer is contained until scoped storage and safe restore are ready.
 * Existing local records and remote snapshots remain retained for reviewed migration.
 */
@Suppress("UNUSED_PARAMETER")
class MemoryBackupManager(
    private val config: SecureConfig,
    backend: BackendSync,
    chats: ChatStore,
    learning: LearningLoop,
    social: co.sanaa.agent.core.social.TikTokSocialStore? = null,
) {
    // Do not stamp today's business identity onto unscoped historical content.
    // No exporter, importer or backend call may precede this decision.
    suspend fun backupNow(): Result = unavailable()
    suspend fun restoreLatest(): Result = unavailable()

    private fun unavailable(): Result = if (!config.memoryBackupEnabled)
        Result(false, "Cloud memory backup is off", 0)
    else Result(false,
        "Cloud memory transfer is paused until business-scoped storage and safe restore are ready. Your existing local memory is kept.", 0)

    data class Result(val success: Boolean, val message: String, val mergedItems: Int)
}
