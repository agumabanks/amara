package co.sanaa.agent.modules

/** Catalogue summaries authorize descriptions and prices, not employment offers or
 * fulfilled orders. Those commitments require the separate verified business workflow. */
object ConversationCommitmentPolicy {
    private val employerClaim = Regex("(?i)\\b(?:we|our (?:shop|company|team))\\s+(?:have|offer|are offering|are hiring|can offer|will offer)\\b.{0,100}\\b(?:jobs?|vacanc(?:y|ies)|positions?|employment)\\b")
    private val availableJobs = Regex("(?i)\\b(?:jobs?|vacanc(?:y|ies)|positions?)\\b.{0,60}\\b(?:available|open|confirmed)\\b")
    private val fulfilment = Regex("(?i)\\b(?:we|I)\\s+(?:can|will|shall|have|already)\\b.{0,100}\\b(?:deliver(?:ed)?|dispatch(?:ed)?|ship(?:ped)?|ready|book(?:ed)?|reserv(?:e|ed))\\b")
    private val settled = Regex("(?i)\\b(?:your (?:order|booking|payment|delivery)|(?:order|booking|payment|delivery))\\s+(?:is|has been|was)\\s+(?:confirmed|received|completed|dispatched|booked|ready)\\b")
    private val timedReady = Regex("(?i)\\bready\\s+(?:by|at)\\s+\\d")
    private val quotePromise = Regex("(?i)\\b(?:i|we)(?:['’]ll|\\s+(?:will|shall))\\s+(?:prepare|create|send|issue)\\b.{0,40}\\b(?:quote|quotation|invoice)\\b")
    private val unconfirmed = Regex("(?i)\\b(?:cannot|can['’]t|not (?:yet )?confirmed|need(?:s)? (?:to be )?confirm|unable to confirm|could not confirm|can['’]t guarantee|cannot guarantee|not guaranteed)\\b")
    fun blocker(reply: String): String? {
        if(Regex("(?i)\\b(?:our loan terms|we (?:offer|provide) loans|flexible repayment|interest rate (?:is|of))\\b").containsMatchIn(reply))
            return "Financial terms need explicit verified owner evidence; generated terms held"
        for (sentence in reply.split(Regex("[.!?\\n]+"))) {
            if (unconfirmed.containsMatchIn(sentence)) continue
            if (employerClaim.containsMatchIn(sentence) || availableJobs.containsMatchIn(sentence))
                return "Employment availability requires verified owner evidence; generated claim held"
            if (quotePromise.containsMatchIn(sentence))
                return "Quote or invoice promise requires a saved business artifact; generated promise held"
            if (fulfilment.containsMatchIn(sentence) || settled.containsMatchIn(sentence) || timedReady.containsMatchIn(sentence))
                return "Order, booking or delivery commitment requires a verified business workflow; generated promise held"
        }
        return null
    }
}
