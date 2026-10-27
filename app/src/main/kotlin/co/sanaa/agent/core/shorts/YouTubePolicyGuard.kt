package co.sanaa.agent.core.shorts

import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.core.AndroidKeystoreCodec
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.work.WorkQueue
import co.sanaa.agent.notifications.NotificationReporter
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Device-wide conservative hold when the observed account is not independently known. */
internal class YouTubePolicyStore(context: Context, private val codec: SecretCodec = AndroidKeystoreCodec(),
    private val emergencyHold: AtomicBoolean = volatileHold) {
    private val prefs = context.getSharedPreferences("youtube_policy_v1", Context.MODE_PRIVATE)
    enum class State { UNKNOWN, DETECTED, OWNER_REVIEWED }
    fun state(now: Long = System.currentTimeMillis()): State = runCatching {
        when {
            emergencyHold.get() || prefs.getBoolean("latched", false) -> State.DETECTED
            prefs.getLong("owner_review_until", 0) > now -> State.OWNER_REVIEWED
            else -> State.UNKNOWN
        }
    }.getOrDefault(State.UNKNOWN)

    /** Hold is persisted before optional evidence work. No release API in this increment. */
    fun latch(text: String): Boolean = synchronized(lock) {
        emergencyHold.set(true)
        val stored = prefs.edit().putBoolean("latched", true).putLong("detected_at", System.currentTimeMillis()).commit()
        if (!prefs.contains("notice")) {
            val chars = text.toCharArray()
            try {
                val encoded = codec.encrypt("amara_youtube_policy_notice", chars)
                check(prefs.edit().putString("notice", encoded.first).putString("notice_iv", encoded.second).commit())
            } catch (_: Exception) {
                prefs.edit().putBoolean("evidence_unavailable", true).commit()
            } finally { chars.fill('\u0000') }
        }
        stored
    }
    fun retainScreenshot(path: String?, failure: String?) {
        prefs.edit().putString("screenshot", path).putString("screenshot_failure", failure).commit()
    }
    fun needsScreenshot(): Boolean = !prefs.contains("screenshot") && !prefs.contains("screenshot_failure")
    companion object {
        private val lock = Any()
        private val volatileHold = AtomicBoolean(false)
    }
}

internal class YouTubePolicyGuard(private val context: Context) {
    private val store = YouTubePolicyStore(context)
    suspend fun observe(actions: AccessibilityActions): YouTubePolicyStore.State {
        val snapshot = actions.snapshot()
        if (snapshot.packageName in PACKAGES) {
            val exactText = snapshot.visibleText.joinToString("\n")
            if (detected(exactText)) {
                val first = store.state() != YouTubePolicyStore.State.DETECTED
                store.latch(exactText)
                // Preserve jobs before screenshots/notifications, which can fail independently.
                WorkQueue(context).use { it.parkYouTubePolicy("POLICY_STATE_DETECTED") }
                ShortsQueue(context).use { it.parkPolicy() }
                if ((first || store.needsScreenshot()) && capturing.compareAndSet(false,true)) {
                    try {
                        val shot = try { actions.captureScreenshot("youtube_policy_notice") }
                            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                            catch (_: Exception) { null }
                        store.retainScreenshot(shot?.path, shot?.failure ?: if (shot == null) "SCREENSHOT_UNAVAILABLE" else null)
                        runCatching {
                            NotificationReporter(context).report("YouTube policy hold",
                                "POLICY_STATE_DETECTED. YouTube jobs are parked for owner review.\n$exactText\nScreenshot: ${shot?.path ?: "unavailable"}",
                                NotificationReporter.Priority.ACTION_NEEDED)
                        }
                    } finally { capturing.set(false) }
                }
            }
        }
        return store.state()
    }
    companion object {
        private val capturing = AtomicBoolean(false)
        val PACKAGES = setOf("com.google.android.youtube", "com.google.android.apps.youtube.creator")
        fun detected(text: String): Boolean = Regex("""(?is)(community guidelines.{0,35}(warning|strike|violation)|(?:copyright|policy) strike|\b[123] (?:active )?strikes?\b|harmful or dangerous content|(?:video|content) (?:has been |was )?removed|removed content|channel warning|policy warning|upload(?:ing|s)? (?:is |are )?restricted|cannot upload|can't upload|policy training|appeal this decision)""").containsMatchIn(text)
        fun canMutate(packageName: String, state: YouTubePolicyStore.State, label: String = "", positional: Boolean = false): Boolean =
            packageName !in PACKAGES || (!positional && state == YouTubePolicyStore.State.OWNER_REVIEWED && !ownerOnly(label))
        fun ownerOnly(label: String): Boolean = Regex("""(?i)\b(appeal|training|dismiss|take action|clear notice)\b""").containsMatchIn(label)
    }
}
