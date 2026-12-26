package co.sanaa.agent.modules

import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.PromptInjectionGuard
import co.sanaa.agent.core.TrustedContent

/** Recomputed from original events, so deletion/reclassification removes a sample immediately.
 * Owner voice contains measurements, never quotes, names, business facts or model replies. */
internal object ConversationLearningProfile {
    const val REVISION = "conversation_learning_1"
    data class Turn(val id: String, val text: String, val at: Long, val provenance: String, val direction: String)
    private const val MAX_AGE = 90L * 86_400_000
    private val words = Regex("[\\p{L}\\p{N}]+")
    private val secret = Regex("(?i)\\b(password|passcode|otp|secret|token|api.?key|pin)\\b")
    private val correction = Regex("(?i)\\b(actually|instead|correction|i meant|not that|no longer|you misunderstood|you got it wrong)\\b")
    private val identity = Regex("(?i)\\b(who is this|who am i talking to|is this a bot|are you (?:a bot|amara)|are you the owner)\\b")

    fun ownerSources(entries:List<co.sanaa.agent.core.DirectoryEntry>)=entries.filter {
        it.classification==co.sanaa.agent.core.Classification.OWNER && !it.isGroup && it.canMonitor &&
            it.ambiguity==co.sanaa.agent.core.Ambiguity.UNIQUE && it.lastVerifiedAt!=null
    }.sortedBy {it.id}.take(4)

    fun ownerTurns(store:ChatStore,entries:List<co.sanaa.agent.core.DirectoryEntry>,scope:String,now:Long):List<Turn> =
        ownerSources(entries).flatMap {owner ->
            (listOf(owner.id)+listOfNotNull(owner.normalizedPhone)).distinct()
                .flatMap {store.learningTurns("$scope:$it",now)}
        }

    fun eligible(turns: List<Turn>, now: Long): List<Turn> = turns.asSequence()
        .filter { it.direction == "received" && it.provenance == ChatStore.PROVENANCE_NOTIFICATION &&
            it.at in (now - MAX_AGE)..now && it.at > 0 && it.text.length in 3..2000 &&
            !secret.containsMatchIn(it.text) &&
            !PromptInjectionGuard.blocksSideEffects(PromptInjectionGuard.scan(TrustedContent.message(it.text))) }
        .sortedByDescending { it.at }.distinctBy { it.id }.distinctBy { it.text.trim() }.take(80).toList()

    fun ownerVoice(turns: List<Turn>, now: Long): String {
        val samples = eligible(turns, now)
        if (samples.size < 3) return ""
        val counts = samples.map { words.findAll(it.text).count() }.sorted()
        val median = counts[counts.size / 2]
        val lowercase = samples.count { t -> t.text.filter(Char::isLetter).let { it.isNotEmpty() && it.none(Char::isUpperCase) } }
        val paragraphs = samples.count { '\n' in it.text }
        val terminal = samples.count { it.text.trimEnd().lastOrNull() in listOf('.', '!', '?') }
        val openings=samples.mapNotNull { words.find(it.text)?.value?.lowercase()?.takeIf { word ->
            word in setOf("hi","hey","hello") } }.groupingBy {it}.eachCount()
        return buildString {
            appendLine("OWNER WRITING PATTERN ($REVISION; ${samples.size} distinct owner-authored incoming messages, last 90 days; measurements only):")
            appendLine(when { median <= 12 -> "Prefer concise conversational phrasing for simple questions."
                median <= 35 -> "Prefer a few natural sentences; explain more when the question needs it."
                else -> "The owner often explains details; give complete relevant explanations without filler." })
            if (lowercase * 4 >= samples.size * 3) appendLine("The owner commonly uses relaxed lowercase phrasing; use a similarly relaxed tone when appropriate.")
            if (paragraphs * 2 >= samples.size) appendLine("Use short paragraphs when explaining several details.")
            if (terminal * 4 <= samples.size) appendLine("Prefer light punctuation; avoid emphatic exclamation marks.")
            openings.maxByOrNull {it.value}?.takeIf {it.value>=3}?.let {
                appendLine("When a greeting is actually needed, the owner's most common observed opening is '${it.key}'. Never repeat greetings mid-conversation.")
            }
            append("Use this only for wording and rhythm. The current client's language, relationship and question take priority. Keep prices, commitments and identity grounded; remain Amara. Never imitate spelling mistakes or copy private owner statements.")
        }
    }

    /** Signals are observations of wording, never a claim that an assistant made an error. */
    fun signals(message: String): Set<String> = buildSet {
        if (correction.containsMatchIn(message)) add("explicit_correction")
        if (identity.containsMatchIn(message)) add("identity_question")
    }

    fun threadGuidance(turns: List<Turn>, now: Long): String {
        val recent = eligible(turns, now).take(20)
        val signals = recent.flatMap { signals(it.text) }.toSet()
        return renderSignals(signals)
    }

    fun renderSignals(signals: Set<String>, scopedThread:Boolean=true): String = buildString {
        if ("explicit_correction" in signals) {
            append(if(scopedThread) "A recent customer message contains an explicit correction. "
                else "Explicit corrections recur across recent conversations. Check whether one applies in this thread before answering. ")
            appendLine("Resolve it against dated messages; use the newest explicit value, preserve negations, and do not repeat the discarded assumption. If its reference is ambiguous, ask one precise question.")
        }
        if ("identity_question" in signals) {
            append(if(scopedThread) "The customer has asked about identity. " else "Identity questions recur across recent conversations. ")
            appendLine("Identify yourself honestly as Amara when relevant and do not write as the human owner.")
        }
    }.trim()
}
