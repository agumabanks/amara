package co.sanaa.agent.core.business

import org.json.JSONArray
import org.json.JSONObject

/** Configuration and local previews; never lead qualification or permission to reply. */
internal object BusinessIntakePlan {
    private val questions = linkedMapOf(
        "service" to "Which product or service would you like?",
        "dates" to "Which date or dates do you have in mind?",
        "group_size" to "How many people is this for?",
        "budget" to "What budget range would you be comfortable sharing? You may skip this.",
        "location" to "Which area is the service needed in?",
        "contact_preference" to "How would you prefer the team to contact you?")
    enum class Answer { SUPPLIED, UNCLEAR, REFUSED }
    data class Context(val business: String, val revision: Int, val conversation: String = "")

    fun configuration(value: Any?): JSONObject {
        if (value == null) return JSONObject().put("version", 1).put("fields", JSONArray())
        require(value is JSONObject && value.keys().asSequence().toSet() == setOf("version", "fields")) { "INTAKE_CONFIG_INVALID" }
        require(value.get("version") == 1) { "INTAKE_VERSION_INVALID" }
        val fields = value.getJSONArray("fields")
        require(fields.length() <= questions.size) { "INTAKE_FIELDS_INVALID" }
        val seen = linkedSetOf<String>()
        for (i in 0 until fields.length()) require(fields.get(i) is String && fields.getString(i) in questions && seen.add(fields.getString(i))) { "INTAKE_FIELDS_INVALID" }
        return JSONObject().put("version", 1).put("fields", JSONArray(seen.toList()))
    }

    fun preview(config: JSONObject, expected: Context, observed: Context,
                answers: Map<String, Answer> = emptyMap(), optedOut: Boolean = false,
                ownerTakeover: Boolean = false, humanOnly: Boolean = false): JSONObject {
        require(expected.business.isNotBlank() && expected.revision > 0 && expected == observed) { "INTAKE_SCOPE_CHANGED" }
        val fields = configuration(config).getJSONArray("fields").let { a -> (0 until a.length()).map(a::getString) }
        require(answers.keys.all { it in fields }) { "INTAKE_ANSWER_FIELD_INVALID" }
        val state = when {
            optedOut -> "STOPPED_OPT_OUT"
            ownerTakeover -> "STOPPED_OWNER_TAKEOVER"
            humanOnly -> "HUMAN_ONLY"
            fields.isEmpty() -> "NOT_CONFIGURED"
            fields.any { answers[it] == null || answers[it] == Answer.UNCLEAR } -> "MISSING_DETAILS"
            else -> "HUMAN_REVIEW_REQUIRED"
        }
        val prompts = JSONArray()
        if (state == "MISSING_DETAILS") fields.filter { answers[it] == null || answers[it] == Answer.UNCLEAR }.take(2).forEach {
            prompts.put(JSONObject().put("field", it).put("question", questions.getValue(it)))
        }
        return JSONObject().put("mode", "LOCAL_PREVIEW_ONLY").put("contract_version", 1)
            .put("business_id", expected.business).put("profile_revision", expected.revision).put("state", state)
            .put("questions", prompts).put("refused_fields", JSONArray(fields.filter { answers[it] == Answer.REFUSED }))
            .put("external_actions_authorized", false).put("qualification_verified", false).put("language_certified", false)
    }
}
