package co.sanaa.agent.core.owner

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/** In-memory, one-use binding. Only a native system-credential callback may finish it. */
internal class OwnerActionChallenge(private val clock: () -> Long = { SystemClock.elapsedRealtime() },
    private val presence: Presence = globalPresence) {
    enum class Purpose { DELETE_BUSINESS_DRAFT, REVIEW_BUSINESS_FACTS, RELEASE_YOUTUBE_POLICY, READ_YOUTUBE_POLICY_EVIDENCE, ALLOW_PUBLIC_BUSINESS_MODEL_DRAFTS, RECORD_PUBLIC_DRAFT_PRACTICE, RECORD_CANONICAL_RECEIPT_OBSERVATIONS, PROPOSE_LEARNING_INVESTIGATION, REVIEW_WHATSAPP_SESSION }
    data class Request(val purpose: Purpose, val businessId: String, val revision: Int, val payloadHash: String)
    data class Pending(val code: Int, val request: Request, val startedAt: Long, val expiresAt: Long)
    sealed class Outcome {
        data class Authorized(val request: Request): Outcome()
        data class Denied(val reason: String): Outcome()
    }
    private var pending: Pending? = null
    @Synchronized fun begin(code: Int, request: Request): Pending {
        check(pending==null) { "OWNER_AUTH_BUSY" }
        require(code in 32000..65000 && request.businessId.isNotBlank() && request.businessId.length<=160 && request.revision>0)
        require(request.payloadHash.matches(Regex("[a-f0-9]{64}")))
        val now=clock();require(now>=0 && now<Long.MAX_VALUE-120000)
        Pending(code,request,now,now+120000).also { pending=it;presence.begin(code,now,it.expiresAt) }
        return pending!!
    }
    @Synchronized fun finish(code: Int, systemAccepted: Boolean): Outcome {
        val item=pending ?: return Outcome.Denied("OWNER_AUTH_UNKNOWN")
        if(item.code!=code) return Outcome.Denied("OWNER_AUTH_UNKNOWN")
        pending=null;presence.end(code)
        val now=clock()
        return when {
            !systemAccepted -> Outcome.Denied("OWNER_AUTH_CANCELLED")
            now<item.startedAt || now>=item.expiresAt -> Outcome.Denied("OWNER_AUTH_EXPIRED")
            else -> Outcome.Authorized(item.request)
        }
    }
    @Synchronized fun cancel() { pending?.let { presence.end(it.code) };pending=null }
    class Presence {
        private val deadlines=ConcurrentHashMap<Int,Long>()
        private val lastStarted=java.util.concurrent.atomic.AtomicLong(-1)
        fun begin(code:Int,startedAt:Long,until:Long) { lastStarted.set(startedAt);deadlines[code]=until }
        fun startedAtOrAfter(startedAt:Long):Boolean=lastStarted.get()>=startedAt
        fun end(code:Int) { deadlines.remove(code) }
        fun active(now:Long):Boolean {
            deadlines.entries.removeIf { now>=it.value }
            return deadlines.isNotEmpty()
        }
    }
    companion object {
        private val globalPresence=Presence()
        fun authenticationPending():Boolean=globalPresence.active(SystemClock.elapsedRealtime()) || OwnerEvidenceAccess.showing()
        fun observationCrossedAuthentication(startedAt:Long):Boolean=authenticationPending() || globalPresence.startedAtOrAfter(startedAt) || OwnerEvidenceAccess.crossed(startedAt)
        fun protectedLabels(packageName:String,labels:Collection<String>):Boolean {
            val text=labels.joinToString(" ")
            if(text.contains("Amara owner authorization",true) || text.contains("Amara policy evidence — owner only",true))return true
            if(packageName !in setOf("com.android.settings","com.android.systemui","co.sanaa.agent"))return false
            return Regex("""(?i)(confirm|enter|verify|use|choose|create|set|change).{0,35}\b(pin|password|pattern|screen lock)\b|device credential""").containsMatchIn(text)
        }
    }
}
