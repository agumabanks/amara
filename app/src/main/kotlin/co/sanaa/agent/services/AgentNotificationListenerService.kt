package co.sanaa.agent.services

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.actions.WhatsAppSessionGuard
import co.sanaa.agent.modules.WhatsAppConversationRoutes
import co.sanaa.agent.modules.WhatsAppNotificationParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException

class AgentNotificationListenerService : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun launchIntake(block: suspend () -> Unit) {
        scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                // Persisted intake and active notification identities remain for
                // governed recovery. An admission failure cannot crash the process.
                Log.e(TAG, "Notification intake deferred: ${error.javaClass.simpleName}")
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        // Recover still-visible inbound events after ColorOS/process reconnection.
        // Stable message timestamps keep this replay idempotent in the durable queue.
        runCatching { activeNotifications }.getOrNull()?.forEach(::onNotificationPosted)
    }

    override fun onDestroy() {
        if(instance === this) instance = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.packageName in co.sanaa.agent.modules.TikTokCommentNotifications.packages) {
            launchIntake {
                val runtime=AgentRuntime.get(applicationContext).awaitReady()
                if(!runtime.config.tikTokCommentsEnabled) return@launchIntake
                val shopScope=runCatching { runtime.currentShopScope() }.getOrDefault("")
                val accountHandle=runtime.dailyPosting.tikTokHandle()
                val inbox=co.sanaa.agent.modules.TikTokCommentInbox(applicationContext)
                val id=try { co.sanaa.agent.modules.TikTokCommentNotifications.capture(sbn,inbox,shopScope,accountHandle) } finally { inbox.close() } ?: return@launchIntake
                runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
                    dedupeKey="tiktok-notification:$id", domain=co.sanaa.agent.core.work.Domain.TIKTOK,
                    kind=co.sanaa.agent.core.work.WorkKind.TIKTOK_COMMENT_REPLY,
                    payload=org.json.JSONObject().put("notification_id",id).put("shop_scope",shopScope).put("account_handle",accountHandle), baseValueKes=25.0,
                    urgencyHalfLifeHours=1.0,estimatedScreenSeconds=60,
                    requires=setOf(co.sanaa.agent.core.work.Capability.SCREEN,co.sanaa.agent.core.work.Capability.NETWORK,
                        co.sanaa.agent.core.work.Capability.GROQ,co.sanaa.agent.core.work.Capability.CONSENT_TIER_2),
                    riskTier=co.sanaa.agent.core.work.RiskTier.MEDIUM))
                runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("tiktok_comment_notification",""))
            }
            return
        }
        if (sbn?.packageName != "com.whatsapp") return
        launchIntake {
            co.sanaa.agent.core.NotificationIntake.persist { captureWhatsApp(sbn) }
        }
    }

    private fun captureWhatsApp(sbn: StatusBarNotification) {
        val parsed = runCatching { WhatsAppNotificationParser.parseAll(sbn.notification) }.getOrElse {
            co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use { intake ->
                intake.unparsed(sbn.key, sbn.postTime, "notification_parse_failed", System.currentTimeMillis())
            }
            Log.w(TAG, "WhatsApp notification retained for parser review")
            return
        }
        co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use { intake ->
            runCatching { WhatsAppNotificationParser.discardedReasons(sbn.notification) }
                .getOrDefault(listOf("notification_entry_parse_failed")).forEachIndexed { index, reason ->
                intake.unparsed("${sbn.key}:$index", sbn.postTime, reason, System.currentTimeMillis())
            }
        }
        parsed.forEach { propose(sbn, it) }
    }

    private fun propose(sbn: StatusBarNotification, parsed: co.sanaa.agent.modules.WhatsAppInbound) {
        val inbound = parsed.copy(messageTimestamp = parsed.messageTimestamp.takeIf { it>0 } ?: sbn.postTime,
            conversationIdentity = WhatsAppConversationRoutes.register(applicationContext, sbn, parsed))
        val now = System.currentTimeMillis()
        // Commit receipt before runtime initialization or any policy filtering.
        // Queue tombstones, rather than an in-memory 30-second cache, dedupe work.
        co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use { intake ->
            val id = intake.received(inbound, sbn.key, now)
            // Preserve the receipt identity, but a repost must not replace an
            // unknown or previous-session message time after owner review.
            val reviewed = WhatsAppSessionGuard.lastReviewedAt(applicationContext)
            if (reviewed > 0 && minOf(sbn.postTime, parsed.messageTimestamp) <= reviewed &&
                inbound.messageTimestamp > reviewed) {
                if (intake.state(id) == "RECEIVED") intake.disposition(id, "HELD_POLICY", "whatsapp_prior_session")
                return
            }
            val age = now - inbound.messageTimestamp
            if (age !in 0..3_600_000L) {
                if (intake.state(id) in setOf("RECEIVED", "NEEDS_REVIEW"))
                    intake.disposition(id, "NEEDS_REVIEW", "old_or_unknown_event_time_no_automatic_replay")
                return
            }
        }
        Log.i(TAG, "WhatsApp inbound received group=${inbound.isGroup}")
        launchIntake {
            val runtime = AgentRuntime.get(applicationContext).awaitReady()
            co.sanaa.agent.core.NotificationIntake.persist {
                co.sanaa.agent.core.work.InboundWorkProposer.offerWhatsApp(runtime, inbound, observedAt = now)
            }
            Log.i(TAG, "WhatsApp inbound proposed to the governed work queue; ingestion_ms=${System.currentTimeMillis() - now}")
        }
    }

    @Volatile private var lastCoverageSweep=0L
    /** Reoffer still-active notifications with their original event identities.
     * Queue tombstones dedupe; this never resurrects completed/review requests. */
    @Synchronized fun recoverActiveWhatsAppMessages(now:Long=System.currentTimeMillis()) {
        if(now-lastCoverageSweep<60_000L)return
        lastCoverageSweep=now
        runCatching {activeNotifications}.getOrNull().orEmpty().filter {it.packageName=="com.whatsapp"}
            .forEach(::onNotificationPosted)
    }

    /** Rebuild only WhatsApp-owned routes; never send or enqueue a reply here. */
    fun refreshWhatsAppRoutes() {
        if (WhatsAppSessionGuard.held(applicationContext)) return
        runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.packageName == "com.whatsapp" }.forEach { sbn ->
                runCatching { WhatsAppNotificationParser.parseAll(sbn.notification) }.getOrNull()?.lastOrNull()?.let {
                    WhatsAppConversationRoutes.register(applicationContext, sbn, it)
                }
            }
    }

    fun refreshTikTokRoutes() {
        val notifications=runCatching { activeNotifications }.getOrNull().orEmpty()
        notifications.filter { it.packageName in co.sanaa.agent.modules.TikTokCommentNotifications.packages }
            .forEach { co.sanaa.agent.modules.TikTokCommentNotifications.refreshRoute(it) }
    }

    override fun onListenerDisconnected() {
        if(instance === this) instance = null
        super.onListenerDisconnected()
        requestRebind(android.content.ComponentName(this,AgentNotificationListenerService::class.java))
    }

    companion object {
        private const val TAG = "SanaaInbound"
        @Volatile var instance: AgentNotificationListenerService? = null
            private set
    }
}
