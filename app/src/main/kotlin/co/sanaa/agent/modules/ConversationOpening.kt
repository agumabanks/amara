package co.sanaa.agent.modules

/** A bare salutation carries no product request; substantive messages use model understanding. */
internal object ConversationOpening {
    fun greetingReply(message: String): String? {
        val words = message.lowercase(java.util.Locale.ROOT).trim()
            .replace(Regex("[!?. ,]+$"), "").replace(Regex("\\s+"), " ")
        return if (words in setOf("hi", "hey", "hello", "hi there", "hey there", "hello there",
                "good morning", "good afternoon", "good evening", "hiya", "hallo"))
            "Hi! How can I help you today?" else null
    }

    const val GUIDANCE = """Understand the buyer's meaning, not a required phrase or keyword.
    A greeting alone calls for a brief warm greeting and one open invitation, never a product list, prices or a sales pitch.
    'What do you sell?', 'what have you got?', 'show me your range' and 'what products are available?' can all request the range; answer the intent using the verified catalogue.
    'Do you have it?' depends on the item already discussed; resolve it from the thread, or ask one short clarification when ambiguous.
    'Hey, how much is the printer?' contains a real question: answer the printer question rather than sending only a greeting.
    For a broad range request, give a compact relevant overview or a few choices, not a long unrelated catalogue dump. Ask what interests them only if that helps narrow it down.
    A returning greeting does not request a recap. Don't resume an old sales pitch unless the buyer refers to it.
    Examples explain intent, not wording to copy. Match language and tone naturally without pretending to be human."""
}
