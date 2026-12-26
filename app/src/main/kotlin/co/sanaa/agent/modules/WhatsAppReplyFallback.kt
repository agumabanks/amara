package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A small grounded fallback when the reply model is unavailable or too slow. */
internal object WhatsAppReplyFallback {
    fun forMessage(incoming: String, stage: ConversationStage, catalogue: List<String> = emptyList(), businessName: String = ""): JSONObject {
        val clean = incoming.trim()
        val greeting = Regex("(?i)^(?:hi|hello|hey|good (?:morning|afternoon|evening))[.! ]*$")
        val thanks = Regex("(?i)^(?:thanks|thank you|okay|ok)[.! ]*$")
        val grounded = if(SalesConversationPolicy.intent(clean)==SalesConversationPolicy.Intent.CORRECTION)
            "Which existing order or design should I apply this correction to?" else catalogueReply(clean, catalogue)
        val (reply, escalate, reason) = when {
            grounded != null -> Triple(grounded, false, "")
            greeting.matches(clean) -> Triple("Hi. How can I help you today?", false, "")
            thanks.matches(clean) -> Triple("You’re welcome.", false, "")
            else -> Triple(
                when {
                    Regex("(?i)\\b(deliver|delivery|pickup|collect)\\b").containsMatchIn(clean) -> "I can’t confirm those delivery or pickup details from the current shop information. They need the manager’s confirmation."
                    Regex("(?i)\\b(pay|payment|refund|deposit)\\b").containsMatchIn(clean) -> "Those payment details need the manager’s confirmation. I don’t have a verified answer to share yet."
                    else -> "Which product, order or service does this refer to?"
                },
                true,
                "The reply service was unavailable, so the requested detail needs manager confirmation.",
            )
        }
        return JSONObject()
            .put("requires_context_review", true)
            .put("messages", JSONArray().put(reply))
            .put("stage", stage.name)
            .put("summary", "Customer message received; any requested business detail still needs confirmation.")
            .put("escalate", escalate)
            .put("escalation_reason", reason)
            .put("model_unavailable", escalate)
            .put("customer_facts", JSONArray())
    }
    private fun catalogueReply(incoming: String, catalogue: List<String>): String? {
        val entries = catalogue.distinct().filter { Regex("^.+ — UGX [0-9,]+$").matches(it) &&
            it.substringAfter(" — UGX ").replace(",", "").toLongOrNull()?.let { price -> price > 0 } == true }.take(200)
        if (entries.isEmpty()) return null
        if (Regex("(?i)\\b(what (?:do you (?:sell|offer)|products|services)|your (?:products|services|catalogue))\\b").containsMatchIn(incoming))
            return "The current catalogue lists " + entries.take(3).joinToString("; ") + "."
        if (!Regex("(?i)\\b(price|cost|how much)\\b").containsMatchIn(incoming)) return null
        val ignored = setOf("price", "cost", "much", "how", "the", "for", "and", "are", "can", "you", "one", "its", "what", "this", "that", "your", "please", "does", "have", "with", "would", "could", "which", "product", "service", "tell", "about", "want", "need", "know", "get", "buy")
        fun words(value: String) = Regex("[a-z0-9]+").findAll(value.lowercase()).map { it.value.removeSuffix("s") }
            .filter { (it.length >= 3 || it.any(Char::isDigit)) && it !in ignored }.toSet()
        val requested = words(incoming)
        if (requested.isEmpty()) return "Which product or service would you like the price for?"
        val matched = entries.filter { words(it.substringBefore(" — UGX")).containsAll(requested) }
        return when (matched.size) {
            1 -> matched.single() + "."
            in 2..3 -> "The catalogue lists " + matched.joinToString("; ") + ". Which one did you mean?"
            else -> null
        }
    }

}
