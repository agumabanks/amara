package co.sanaa.agent.modules

/** A bare salutation carries no product request; substantive messages use model understanding. */
internal object ConversationOpening {
    fun introduction(businessName: String = "", hour: Int = java.time.ZonedDateTime.now(java.time.ZoneId.of("Africa/Kampala")).hour): String {
        val greeting = when(hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
        val identity = businessName.trim().takeIf { it.isNotEmpty() }?.let { "Amara, the business assistant for $it" } ?: "Amara, the business assistant here"
        return "$greeting. I hope you’re well. My name is $identity.\n\nHow may we assist you today?"
    }

    fun greetingReply(message: String, businessName: String = "", returning: Boolean = false): String? {
        val words = message.lowercase(java.util.Locale.ROOT).trim()
            .replace(Regex("[!?. ,]+$"), "").replace(Regex("\\s+"), " ")
        return if (words in setOf("hi", "hey", "hello", "hi there", "hey there", "hello there",
                "good morning", "good afternoon", "good evening", "hiya", "hallo",
                "how are you", "how have you been", "hello how are you", "hi how are you", "hey bro", "hey brother"))
            if(returning) "Hello again. How may I help you today?" else introduction(businessName) else null
    }

    const val GUIDANCE = """Understand the buyer's meaning, not a required phrase or keyword.
    A greeting alone calls for a brief warm greeting and one open invitation, never a product list, prices or a sales pitch.
    On a first greeting, introduce yourself as Amara, the business assistant for the verified business, with a courteous local-time greeting. On later turns, continue without repeating the introduction. Answer honestly if asked whether automated; do not open every exchange with an AI disclaimer.
    Friendly small talk such as 'how are you?' can receive a courteous response and an invitation to explain their need. Reserve owner handoff for requests needing the owner's personal answer or commitment.
    'What do you sell?', 'what have you got?', 'show me your range' and 'what products are available?' can all request the range; answer the intent using the verified catalogue.
    'Do you have it?' depends on the item already discussed; resolve it from the thread, or ask one short clarification when ambiguous.
    'Hey, how much is the printer?' contains a real question: answer the printer question rather than sending only a greeting.
    For a broad range request, give a compact relevant overview or a few choices, not a long unrelated catalogue dump. Ask what interests them only if that helps narrow it down.
    A returning greeting does not request a recap. Don't resume an old sales pitch unless the buyer refers to it.
    Examples explain intent, not wording to copy. Match language and tone naturally without pretending to be human."""
}
