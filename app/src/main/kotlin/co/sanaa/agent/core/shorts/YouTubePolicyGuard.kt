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
internal class YouTubePolicyStore(private val context: Context, private val codec: SecretCodec = AndroidKeystoreCodec(),
    private val emergencyHold: AtomicBoolean = volatileHold) {
    private val prefs = context.getSharedPreferences("youtube_policy_v1", Context.MODE_PRIVATE)
    enum class State { UNKNOWN, DETECTED, OWNER_REVIEWED }
    fun state(now: Long = System.currentTimeMillis()): State = runCatching {
        when {
            emergencyHold.get() || prefs.getBoolean("latched", false) -> State.DETECTED
            prefs.getLong("owner_review_at", 0) in 1..now &&
                prefs.getLong("owner_review_until", 0) > now &&
                prefs.getLong("owner_review_until", 0) - prefs.getLong("owner_review_at", 0) == REVIEW_VALIDITY_MS &&
                ShortsMediaPolicy.validHandle(ShortsSettings(context).channel) &&
                prefs.getString("owner_review_channel", "").equals(ShortsSettings(context).channel, true) -> State.OWNER_REVIEWED
            else -> State.UNKNOWN
        }
    }.getOrDefault(State.UNKNOWN)

    fun reviewExpiresAt(): Long = if (state() == State.OWNER_REVIEWED)
        prefs.getLong("owner_review_until", 0) else 0

    /** Hold is persisted before optional evidence work. A new notice invalidates any pending review. */
    fun latch(text: String): Boolean = synchronized(lock) {
        emergencyHold.set(true)
        val stored = prefs.edit().putBoolean("latched", true).putLong("detected_at", System.currentTimeMillis())
            .putLong("policy_revision", Math.addExact(prefs.getLong("policy_revision", 0), 1)).commit()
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
    fun retainScreenshot(path: String?, failure: String?): Unit = synchronized(lock) {
        prefs.edit().putString("screenshot", path).putString("screenshot_failure", failure).commit()
    }
    fun needsScreenshot(): Boolean = !prefs.contains("screenshot") && !prefs.contains("screenshot_failure")

    /** Bound to the current channel and captured evidence before native device authentication. */
    fun reviewRequest(): co.sanaa.agent.core.owner.OwnerActionChallenge.Request = synchronized(lock) {
        val channel = ShortsSettings(context).channel
        require(ShortsMediaPolicy.validHandle(channel)) { "Choose the YouTube channel before reviewing its policy status" }
        co.sanaa.agent.core.owner.OwnerActionChallenge.Request(
            co.sanaa.agent.core.owner.OwnerActionChallenge.Purpose.RELEASE_YOUTUBE_POLICY, channel.lowercase(java.util.Locale.ROOT), 1,
            co.sanaa.agent.core.ContentHashing.hash(JSONObject().put("channel", channel)
                .put("evidence", evidence().fingerprint).put("revision", prefs.getLong("policy_revision", 0))
                .put("latched", prefs.getBoolean("latched", false)).put("emergency", emergencyHold.get())
                .put("reviewed_at", prefs.getLong("owner_review_at", 0))
                .put("reviewed_until", prefs.getLong("owner_review_until", 0)).toString()))
    }

    /** Called only after explicit owner confirmation and native screen-lock authentication.
     * Retains evidence and every parked job/receipt; only future work can become eligible. */
    fun recordOwnerReview(authorization: co.sanaa.agent.core.owner.OwnerActionChallenge.Outcome,
        now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val accepted = authorization as? co.sanaa.agent.core.owner.OwnerActionChallenge.Outcome.Authorized
            ?: error("OWNER_AUTH_NOT_GRANTED")
        check(accepted.request == reviewRequest()) { "Policy evidence or channel changed; review again" }
        require(now > 0 && now <= Long.MAX_VALUE - REVIEW_VALIDITY_MS)
        check(prefs.edit().putBoolean("latched", false).putLong("owner_review_at", now)
            .putLong("owner_review_until", now + REVIEW_VALIDITY_MS)
            .putString("owner_review_channel", accepted.request.businessId).commit())
        emergencyHold.set(false)
    }
    class Evidence(val text:String?,val detectedAt:Long,val screenshot:String?,val screenshotFailure:String?,val evidenceUnavailable:Boolean,val screenshotHash:String?) {
        val fingerprint:String get()=co.sanaa.agent.core.ContentHashing.hash(JSONObject()
            .put("text",text ?: JSONObject.NULL).put("at",detectedAt).put("screenshot",screenshot ?: JSONObject.NULL)
            .put("screenshot_hash",screenshotHash ?: JSONObject.NULL).put("failure",screenshotFailure ?: JSONObject.NULL).put("unavailable",evidenceUnavailable).toString())
    }
    fun evidence():Evidence=synchronized(lock) {
        var unavailable=prefs.getBoolean("evidence_unavailable",false)
        val text=if(!prefs.contains("notice"))null else try {
            val chars=codec.decrypt("amara_youtube_policy_notice",prefs.getString("notice",null)!!,prefs.getString("notice_iv",null)!!)
            try { String(chars) } finally { chars.fill('\u0000') }
        } catch(_:Exception) { unavailable=true;null }
        val path=prefs.getString("screenshot",null)
        val hash=runCatching {
            co.sanaa.agent.core.owner.PolicyEvidenceActivity.safeScreenshot(context.filesDir,path)?.let { file ->
                val digest=java.security.MessageDigest.getInstance("SHA-256")
                file.inputStream().use { input -> val buffer=ByteArray(8192);while(true) { val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n) } }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        }.getOrNull()
        Evidence(text,prefs.getLong("detected_at",0),path,prefs.getString("screenshot_failure",null),unavailable,hash)
    }
    companion object {
        const val REVIEW_VALIDITY_MS = 24 * 60 * 60_000L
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
        // A generic acknowledgement may clear a notice whose wording was not recognised.
        // Prefer an owner handoff even when this also blocks an ordinary YouTube overlay.
        fun ownerOnly(label: String): Boolean {
            val normalized = java.text.Normalizer.normalize(label, java.text.Normalizer.Form.NFKD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase(java.util.Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), " ").trim()
            if (Regex("""\b(appeal|training|dismiss|take action|clear notice|faire appel|formation|ignorer|effacer l avis)\b""")
                    .containsMatchIn(normalized)) return true
            val control = normalized.replace(Regex("""\s+(button|bouton)$"""), "")
            return control in setOf("ok", "okay", "got it", "close", "not now", "understood", "skip",
                "i understand", "acknowledge", "d accord", "compris", "j ai compris", "fermer",
                "pas maintenant", "plus tard", "passer")
        }
    }
}
