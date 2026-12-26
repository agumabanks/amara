package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** Keep an itemized quote intact. A model's standalone assumption about
 * unpriced production options is not evidence of an additional charge. */
internal object UnquotedExtras {
    private val claim = Regex(
        """(?i)(?:^|(?<=[.!?])\s+)(?:printing|revisions?)(?:\s+(?:and|or)\s+(?:any\s+)?(?:printing|revisions?))?\s+(?:(?:would|will|may|could)\s+(?:be|cost)|costs?|is|are)\s+(?:extra|additional|charged separately)(?=\s*[.!?]|\s*$)"""
    )
    fun ground(value:JSONObject):JSONObject {
        if (SalesReplyUnderstanding.schema.validate(value).isNotEmpty() || value.optBoolean("requires_context_review") ||
            value.optString("conversation_intent")!="NEW_INQUIRY") return value
        val messages=WhatsAppReplyDraftPolicy.messages(value)
        val revised=messages.map { text ->
            claim.replace(text) { match ->
                val space=if(match.range.first==0) "" else " "
                space+"Any additional charges need confirmation"
            }
        }
        if(revised==messages)return value
        return JSONObject(value.toString()).put("messages",JSONArray(revised))
            .put("summary","Customer asked about pricing. Additional charges were not confirmed.")
    }
}
