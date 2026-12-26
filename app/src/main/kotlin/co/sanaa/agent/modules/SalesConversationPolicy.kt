package co.sanaa.agent.modules

/** Narrow rules backed by observed pilot failures; uncertainty remains a question or handoff. */
internal object SalesConversationPolicy {
    enum class Intent { ACKNOWLEDGEMENT, WRONG_CHAT, PERSONAL, CORRECTION, BUSINESS }
    fun intent(message: String): Intent {
        val text=message.trim()
        if(Regex("(?i)\\b(wrong (?:chat|number)|mistakenly sent|don['’]?t need (?:any )?help|do not (?:reply|message)|stop (?:replying|messaging))\\b").containsMatchIn(text)) return Intent.WRONG_CHAT
        if(Regex("(?i)^(?:ok(?:ay)?(?: (?:boss|sir|please|then|good))?|thanks(?: a lot)?|thank you(?: very much)?|alright|got it)[.! ,👌👍🙏]*$").matches(text)) return Intent.ACKNOWLEDGEMENT
        if(Regex("(?i)^(?:you left me)[.! ?😭😂]*$").matches(text)) return Intent.PERSONAL
        if(Regex("(?i)\\b(instead|actually|change|correct|edit|soft copy|already ordered|existing order)\\b").containsMatchIn(text)) return Intent.CORRECTION
        return Intent.BUSINESS
    }
    fun needsQuietAcknowledgement(message:String,previousSent:String?):Boolean =
        intent(message)==Intent.ACKNOWLEDGEMENT && previousSent?.trim()?.endsWith("?")!=true
    fun placeholder(text: String): Boolean = Regex("(?i)\\b(?:msg\\s*[0-9]+|message[_ ]?[0-9]+|insert (?:reply|response) here|your (?:reply|response) here|lorem ipsum)\\b")
        .containsMatchIn(text)
    fun businessClaimBlocker(incoming: String, reply: String): String? {
        if(placeholder(reply))return "Placeholder output rejected; a fresh customer answer is required"
        if(intent(incoming)==Intent.CORRECTION && ConversationCorrectionPolicy.unsupportedPromise(reply))
            return "Requested correction needs verified manager action; an unsupported edit promise cannot be sent"
        if(intent(incoming)==Intent.CORRECTION && Regex("(?i)\\b(how many (?:do you|would you)|how many.*need|buy (?:a |another )?new)\\b").containsMatchIn(reply))
            return "Existing request correction needs context; no new sale assumed"
        if(intent(incoming)==Intent.CORRECTION && Regex("(?i)\\b(?:we can|we will|i will|i['’]ll)\\b.{0,40}\\b(?:edit|change|set|correct)\\b").containsMatchIn(reply))
            return "Requested change needs verification before a completion or capability promise"
        return null
    }
    fun guidance(message: String): String = when(intent(message)) {
        Intent.CORRECTION -> "This may change an existing request. Identify the prior item/order/design and latest correction. Do not quote a replacement purchase or restart discovery. Ask one specific question if the original reference is missing."
        else -> "Answer the current need using the visible conversation and verified catalogue. Separate a new inquiry, support, order correction and personal chat. Choose one useful next step; never infer a sale from an acknowledgement."
    }
}
