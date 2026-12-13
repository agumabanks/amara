package co.sanaa.agent.modules

import org.json.JSONObject

/** One extra read-only decision per community cycle, inside the original model timeout.
 * A fresh quote still goes through every normal response and dispatch check. */
internal class TikTokCaptionReview {
    private var used = false
    var observation: String? = null
        private set
    var held = false
        private set

    private fun mismatch(draft: JSONObject, caption: String): Boolean {
        if (draft.optString("action") != "comment") return false
        val quote = draft.optString("evidence")
        return quote.trim().length < 8 || !caption.contains(quote)
    }

    suspend fun check(first: JSONObject, caption: String, allowed: () -> Boolean,
                      reconsider: suspend () -> JSONObject): JSONObject? {
        held = false
        if (!mismatch(first, caption)) return first
        held = true
        observation = "caption_quote_missing"
        if (used || first.optDouble("relevance", 0.0) !in 0.8..1.0 || !allowed()) return null
        used = true
        observation = "caption_review_interrupted"
        val revised = reconsider()
        if (mismatch(revised, caption) || revised.optString("action") !in setOf("comment","skip")) {
            observation = "caption_quote_missing"
            return null
        }
        held = false
        observation = if (revised.optString("action") == "comment") "caption_quote_matched" else "caption_review_skipped"
        return revised
    }

    companion object {
        // Only these codes can leave the phone. Keep navigation outcomes independent.
        fun holdCode(outcome:String?, value:String?):String? = if (outcome != "FAILED") null else value?.takeIf {
            it in setOf("comment_composer_not_bound","tablet_composer_not_bound","comment_composer_unavailable",
                "comment_sheet_or_staged_text_not_bound","comment_text_not_staged","comment_editor_unavailable_or_ambiguous",
                "comment_entry_unavailable_or_ambiguous","comment_editor_contains_draft","post_identity_changed_or_unreadable",
                "comment_post_or_composer_changed","comment_send_control_changed","comment_send_control_unavailable_or_ambiguous")
        }

        fun reportCode(value: String?): String? = value?.takeIf {
            it in setOf("caption_quote_missing", "caption_quote_matched", "caption_review_skipped", "caption_review_interrupted")
        }
    }
}
