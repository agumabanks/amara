package co.sanaa.agent.services

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.DeviceActivityMonitor
import co.sanaa.agent.modules.WhatsAppNotificationParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException

open class AccessibilityAgentService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastNotificationSignature = ""
    private var lastNotificationAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        interrupted = false
        co.sanaa.agent.actions.WhatsAppSessionGuard.invalidateHome()
        instance = this
        runCatching {
            serviceInfo = serviceInfo?.also(::configurePhoneControlInfo)
        }.onFailure {
            // On some OEM builds and on Robolectric the AccessibilityServiceInfo
            // may be null at bind time; the default service-info from the
            // manifest remains in effect, which is acceptable for our needs.
            android.util.Log.w("SanaaA11y", "serviceInfo override skipped: ${it.message}")
        }
        co.sanaa.agent.permissions.SelfHealingPermissionManager(applicationContext)
            .markAccessibilityServiceAlive()
        android.util.Log.i("SanaaA11y", "Accessibility service connected and configured")
    }

    internal fun configurePhoneControlInfo(info: AccessibilityServiceInfo) {
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        info.eventTypes = AccessibilityEvent.TYPES_ALL_MASK
    }

    @androidx.annotation.VisibleForTesting
    internal fun invokeOnServiceConnectedForTest() {
        onServiceConnected()
    }

    /** Reapply unchanged service information to invalidate Android's node cache.
     * Public SDK path on Android 11; retains flags and all owner permissions. */
    fun refreshScreenObservation(): Boolean {
        val info = serviceInfo ?: return false
        return runCatching { serviceInfo = info; true }.getOrDefault(false)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        interrupted = false
        try {
            DeviceActivityMonitor.observe(event.eventType, eventUptimeMillis = event.eventTime,
                editableTextChange = event.eventType != AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED ||
                    event.source?.let { it.isEditable && it.isFocused } == true)
            if (event.packageName?.toString() == "com.whatsapp") {
                co.sanaa.agent.actions.WhatsAppSessionGuard.observe(applicationContext, event) { rootInActiveWindow }
            }
            if (event.packageName?.toString() == "com.zhiliaoapp.musically" &&
                event.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
                val text = event.text.joinToString("\n")
                co.sanaa.agent.modules.TikTokStoryConfirmation.observe(event.packageName.toString(),text,System.currentTimeMillis())
                android.util.Log.i("SanaaTikTokNotice",text.take(180))
            }
            if (event.packageName?.toString() != "com.whatsapp" || event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return
            // A structured WhatsApp-owned notification has the same shortcut,
            // sender, message and original time as listener intake. Queue tombstones
            // dedupe both paths, including after listener reconnect/process death.
            val now = System.currentTimeMillis()
            val owned = (event.parcelableData as? android.app.Notification)?.let {
                co.sanaa.agent.modules.WhatsAppAccessibilityIntake.read(applicationContext,it,now)
            }.orEmpty()
            if (owned.isNotEmpty()) {
                scope.launch {
                  try {
                    owned.forEach { inbound ->
                        co.sanaa.agent.core.NotificationIntake.persist {
                            co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use {
                                it.received(inbound,"accessibility-shortcut:${inbound.conversationIdentity}",now)
                            }
                        }
                        val runtime=AgentRuntime.get(applicationContext).awaitReady()
                        runtime.evaluation.record("whatsapp_structured_accessibility_intake",fields=org.json.JSONObject()
                            .put("shared_notification_identity",true).put("send_attempted",false))
                        co.sanaa.agent.core.work.InboundWorkProposer.offerWhatsApp(runtime,inbound,observedAt=now)
                    }
                  } catch (cancelled: CancellationException) { throw cancelled }
                  catch (error: Exception) { android.util.Log.e("SanaaA11y", "Structured intake deferred: ${error.javaClass.simpleName}") }
                }
                return
            }
            val text = event.text.joinToString(" ").trim()
            if (text.isBlank()) return
            if (text == lastNotificationSignature && now - lastNotificationAt < 30_000) return
            lastNotificationSignature = text
            lastNotificationAt = now
            // The notification listener owns exact route/message identities. A flat
            // accessibility echo must not create a second, guessed conversation.
            if (AgentNotificationListenerService.instance == null) {
                val inbound = (WhatsAppNotificationParser.parseAccessibility(text) ?: return)
                    .copy(messageTimestamp = now, conversationIdentity = "wa-a11y:${event.eventTime}")
                val originalEventTime = event.eventTime
                scope.launch {
                  try { co.sanaa.agent.core.NotificationIntake.persist {
                    co.sanaa.agent.core.WhatsAppIntakeStore(applicationContext).use { intake ->
                        val id = intake.received(inbound, "accessibility:$originalEventTime", now)
                        intake.disposition(id, "NEEDS_REVIEW", "notification_listener_unavailable_no_exact_route")
                    }
                  } } catch (cancelled: CancellationException) { throw cancelled }
                  catch (error: Exception) { android.util.Log.e("SanaaA11y", "Unrouted intake deferred: ${error.javaClass.simpleName}") }
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("SanaaA11y", "Event handling error: ${e.message}")
        }
    }

    override fun onInterrupt() {
        interrupted = true
        co.sanaa.agent.actions.WhatsAppSessionGuard.invalidateHome()
        android.util.Log.w("SanaaA11y", "Accessibility service interrupted; screen work is blocked until events resume")
    }

    override fun onDestroy() {
        if (instance === this) {
            co.sanaa.agent.actions.WhatsAppSessionGuard.invalidateHome()
            instance = null
        }
        scope.cancel()
        super.onDestroy()
        android.util.Log.w("SanaaA11y", "Accessibility service destroyed; waiting for Android to reconnect")
    }

    companion object {
        @Volatile
        var instance: AccessibilityAgentService? = null
            private set

        @Volatile
        private var interrupted = false

        fun isBound(): Boolean = instance != null && !interrupted

        @androidx.annotation.VisibleForTesting
        internal fun setInstanceForTest(value: AccessibilityAgentService?) {
            instance = value
            interrupted = false
        }
    }
}
