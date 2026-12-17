package co.sanaa.agent.modules

import co.sanaa.agent.core.work.WorkStatus
import co.sanaa.agent.core.work.FailureClass
import co.sanaa.agent.core.work.FailureInfo

/** A failed read is not evidence that the feed contains no relevant posts. */
internal object TikTokCommunityObservation {
    fun budgetOutcome(validatedDecisions:Int,modelFailureKind:String,lastAction:String?=null):String =
        if(validatedDecisions>0 && modelFailureKind.isBlank() && lastAction in setOf(null,"skip")) "NO_RELEVANT_POST"
        else "BUDGET_DEFERRED"
    fun blocker(observed: Int, outcome: String): String? =
        if (observed == 0 && outcome == "NO_RELEVANT_POST")
            "TikTok post captions could not be read; community discovery is unverified"
        else null

    fun status(outcome: String, blocked: String): WorkStatus = when {
        blocked == "Public interactions are disabled" -> WorkStatus.SKIPPED
        blocked == co.sanaa.agent.actions.TikTokDraftResume.OWNER_MESSAGE ||
            blocked == co.sanaa.agent.actions.TikTokDraftResume.COMMENT_MESSAGE -> WorkStatus.ESCALATED
        blocked.isNotBlank() -> WorkStatus.FAILED
        outcome in setOf("NO_RELEVANT_POST", "YIELDED_TO_PRIORITY_WORK") -> WorkStatus.SKIPPED
        outcome in setOf("MODEL_DEFERRED","BUDGET_DEFERRED","RESERVE_FAILED") -> WorkStatus.SKIPPED
        outcome == "UNCERTAIN" -> WorkStatus.ESCALATED
        outcome == "FAILED" -> WorkStatus.PARTIAL
        outcome == "VERIFIED" -> WorkStatus.DONE
        else -> WorkStatus.FAILED
    }

    fun failure(outcome: String, blocked: String, modelFailureKind: String = ""): FailureInfo? = when {
        blocked == co.sanaa.agent.actions.TikTokDraftResume.OWNER_MESSAGE ||
            blocked == co.sanaa.agent.actions.TikTokDraftResume.COMMENT_MESSAGE -> FailureInfo(FailureClass.POLICY_BLOCKED, blocked, false)
        blocked == "Public interactions are disabled" -> null
        blocked.isNotBlank() -> FailureInfo(FailureClass.UI_MISMATCH, blocked, true)
        outcome == "MODEL_DEFERRED" && modelFailureKind == "KEY_NOT_CONFIGURED" ->
            FailureInfo(FailureClass.PRECONDITION_GONE,"Community brain is not configured; no comment dispatched", false)
        outcome == "MODEL_DEFERRED" && modelFailureKind == "PERMANENT_CLIENT" ->
            FailureInfo(FailureClass.APP_STATE,"Community brain request was rejected; check provider configuration. No comment dispatched", false)
        outcome == "MODEL_DEFERRED" && modelFailureKind == "POLICY_REJECTED" ->
            FailureInfo(FailureClass.POLICY_BLOCKED,"Community brain declined this request; no comment dispatched", false)
        outcome == "MODEL_DEFERRED" && modelFailureKind == "LOCAL_PREPARATION_FAILURE" ->
            FailureInfo(FailureClass.APP_STATE,"Community decision preparation failed locally; no comment dispatched", true, retryAfterMs = 5 * 60_000L)
        outcome == "MODEL_DEFERRED" -> FailureInfo(FailureClass.TRANSIENT_NETWORK,
            "Community decision service unavailable${if(modelFailureKind in setOf("RATE_LIMITED","TIMEOUT","TRANSPORT","CIRCUIT_OPEN","SERVER_RETRYABLE","SCHEMA_VIOLATION","MALFORMED_ENVELOPE","MALFORMED_ASSISTANT_JSON")) " ($modelFailureKind)" else ""}; no comment dispatched", true, retryAfterMs = 5 * 60_000L)
        outcome == "BUDGET_DEFERRED" -> FailureInfo(FailureClass.APP_STATE,
            "Community preparation budget reached; no comment dispatched in this opportunity", true, retryAfterMs = 5 * 60_000L)
        outcome == "RESERVE_FAILED" -> FailureInfo(FailureClass.APP_STATE,
            "Comment reservation failed; post remains eligible for retry", true, retryAfterMs = 5 * 60_000L)
        outcome == "DISCOVERY_STALLED" -> FailureInfo(FailureClass.UI_MISMATCH,
            "TikTok search or post navigation did not produce a readable result; no comment dispatched", true, retryAfterMs = 5 * 60_000L)
        outcome in setOf("VERIFIED", "NO_RELEVANT_POST", "YIELDED_TO_PRIORITY_WORK") -> null
        else -> FailureInfo(FailureClass.UNKNOWN, "TikTok interaction: $outcome", false)
    }
}
