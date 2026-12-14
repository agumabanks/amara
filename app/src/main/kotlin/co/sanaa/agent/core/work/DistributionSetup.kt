package co.sanaa.agent.core.work

import co.sanaa.agent.core.SokoSharedFolder
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.instagram.InstagramSettings
import co.sanaa.agent.core.instagram.InstagramPreparationRetryClock
import co.sanaa.agent.core.shorts.*

/** Sample at opted-in sync even when discovery cannot propose a job. Never launch either app. */
internal object DistributionSetup {
    fun observe(runtime:AgentRuntime,scope:String):Boolean {
        val context=runtime.applicationContext
        val outbox=runtime.backend.eventOutbox
        fun installed(pkg:String)=context.packageManager.getLaunchIntentForPackage(pkg)!=null
        val config=runtime.config
        if(scope.isBlank() || !config.telemetryOptIn || !config.configSyncEnabled || !config.ownerAllowsWork())return false
        val community=when {
            !config.tikTokSocialEnabled || !config.tikTokCommentsEnabled -> "community_disabled"
            !config.tikTokTestMode -> "community_feed_disabled"
            else -> "community_configured"
        }
        val communitySaved=outbox.enqueueSetup(scope,"tiktok",community)
        val wa=when {
            !config.whatsAppGroupsEnabled || !config.whatsAppStatusEnabled -> "group_status_disabled"
            !GroupStatusEnrollment.enabled(context,scope) -> "group_status_enrollment_missing"
            !java.io.File(context.noBackupFilesDir,"group-status-exclusions").isFile -> "group_assignment_missing"
            !SokoSharedFolder(context).hasSokoTree() -> "soko_folder_missing"
            else -> "group_status_configured"
        }
        val waSaved=outbox.enqueueSetup(scope,"whatsapp",wa)
        val ig=InstagramSettings(context)
        val instagram=when {
            !ig.enabled -> "disabled"
            !installed("com.instagram.android") -> "app_missing"
            !InstagramSettings.validAccount(ig.account) -> "account_pending"
            InstagramPreparationRetryClock(context).channelEligibleAt(ig.account,scope)>System.currentTimeMillis() ->
                "preparation_cooldown"
            else -> "configured"
        }
        val saved=outbox.enqueueSetup(scope,"instagram",instagram)
        val yt=ShortsSettings(context)
        val youtube=when {
            !yt.enabled -> "disabled"
            !installed("com.google.android.youtube") -> "app_missing"
            !ShortsMediaPolicy.validHandle(yt.channel) -> "channel_missing"
            else -> when(YouTubePolicyStore(context).state()) {
                YouTubePolicyStore.State.DETECTED -> "restriction_detected"
                YouTubePolicyStore.State.UNKNOWN -> "review_required"
                YouTubePolicyStore.State.OWNER_REVIEWED -> when {
                    !yt.audioCleared -> "audio_permission_required"
                    runtime.dailyPosting.mode("youtube")=="daily" &&
                        runtime.dailyPosting.boundProposalAccount("youtube",yt.channel)?.shop!=scope -> "schedule_binding_missing"
                    else -> "configured"
                }
            }
        }
        return outbox.enqueueSetup(scope,"youtube",youtube) || saved || waSaved || communitySaved
    }
}
