package co.sanaa.agent.core.work

import android.content.Context
import co.sanaa.agent.core.Redactor
import org.json.JSONObject
import java.util.UUID

/**
 * Records WHAT Amara did — not what was said — as compact, privacy-safe brain
 * trace events in the existing durable [AgentEventOutbox]. There is no second
 * upload path: BackendSync.syncEvents() already ships these with consent,
 * dedupe and a signed shop binding.
 *
 * Rules:
 *  - Only allow-listed kinds/steps/decisions reach the fact payload.
 *  - No message text, contact, target, caption or file path is ever recorded.
 *  - trace_parent links a step to its work item so the admin brain map can
 *    nest nodes inside nodes (work → decisions → side effects → outcome).
 */
object BrainTrace {
    private const val MAX_FACTS = 15

    private val KINDS = setOf(
        "work", "decision", "message", "side_effect", "learning", "recovery", "perception",
    )
    private val STEPS = setOf(
        "proposed", "started", "observed", "classified", "decided", "prepared",
        "dispatched", "verified", "failed", "escalated", "learned", "skipped",
    )
    private val DECISIONS = setOf(
        "send", "silent", "escalate", "defer", "retry", "skip", "approve", "reject", "pause", "resume",
    )
    private val OUTCOMES = setOf("done", "failed", "partial", "skipped", "escalated", "uncertain", "started")
    private val CHANNELS = setOf("whatsapp", "tiktok", "youtube", "instagram", "soko", "jiji", "local")

    private fun safe(value: String?, allowed: Set<String>): String? =
        value?.trim()?.lowercase()?.takeIf { it in allowed }

    /**
     * Enqueue a trace step. [traceParent] is normally the job UUID of the work
     * item; [kind] groups the step; [step] is the phase. Counts are expressed as
     * integers; nothing free-form is accepted.
     */
    fun record(
        outbox: AgentEventOutbox,
        kind: String,
        step: String,
        traceParent: String? = null,
        channel: String? = null,
        decision: String? = null,
        outcome: String? = null,
        messageCount: Int? = null,
        confidence: Int? = null,
        durationBucket: String? = null,
        learningKey: String? = null,
    ): Boolean {
        val facts = JSONObject()
        safe(kind, KINDS)?.let { facts.put("trace_kind", it) } ?: return false
        safe(step, STEPS)?.let { facts.put("trace_step", it) } ?: return false
        traceParent?.takeIf { it.length <= 64 && it.matches(Regex("[a-zA-Z0-9_.:-]+")) }
            ?.let { facts.put("trace_parent", it) }
        safe(channel, CHANNELS)?.let { facts.put("channel", it) }
        safe(decision, DECISIONS)?.let { facts.put("decision", it) }
        safe(outcome, OUTCOMES)?.let { facts.put("outcome", it) }
        messageCount?.takeIf { it in 0..1000 }?.let { facts.put("message_count", it) }
        confidence?.takeIf { it in 0..100 }?.let { facts.put("confidence", it) }
        learningKey?.takeIf { it.length <= 60 && it.matches(Regex("[a-z0-9_.-]{1,60}")) }
            ?.let { facts.put("learning_key", it) }
        safe(durationBucket, setOf("lt1s", "1s_10s", "10s_1m", "1m_10m", "gt10m"))
            ?.let { facts.put("duration_bucket", it) }
        if (facts.length() == 0 || facts.length() > MAX_FACTS) return false

        return runCatching {
            outbox.enqueueTrace(
                eventType = when (facts.optString("trace_kind")) {
                    "decision" -> "brain.decision"
                    "message" -> "brain.message"
                    "learning" -> "brain.learning"
                    else -> "brain.trace"
                },
                operation = facts.optString("trace_step"),
                platform = facts.optString("channel").ifBlank { "local" },
                status = facts.optString("outcome").ifBlank { "started" },
                facts = facts,
            )
        }.getOrDefault(false)
    }
}
