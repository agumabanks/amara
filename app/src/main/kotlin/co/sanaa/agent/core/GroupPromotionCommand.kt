package co.sanaa.agent.core

/** Deterministic owner-only commands; quoted group messages never enter this path. */
internal object GroupPromotionCommand {
    data class Request(val reset: Boolean, val intervalMinutes: Int? = null)
    private val command = Regex(
        "^(?:please\\s+)?(?:(reset)(?:\\s+(?:group\\s+promotions|now))?\\s+and\\s+)?(?:post|send|share)(?:\\s+(?:ads|promotions))?\\s+(?:in|to)\\s+all\\s+(?:the\\s+)?(?:allowed|approved|enabled)\\s+(?:whatsapp\\s+)?groups(?:\\s+now)?(?:\\s+every\\s+(\\d+)\\s+(minutes?|hours?|days?))?[.!]?$",
        RegexOption.IGNORE_CASE)
    fun parse(text: String): Request? {
        val match = command.matchEntire(text.trim()) ?: return null
        val amount = if (match.groupValues[2].isBlank()) null else match.groupValues[2].toLongOrNull() ?: return null
        val interval = if (amount == null) null else {
            val multiplier = when { match.groupValues[3].startsWith("hour",true) -> 60L
                match.groupValues[3].startsWith("day",true) -> 1440L; else -> 1L }
            if (amount !in 1..10080 || amount * multiplier !in 10..10080) return null
            (amount * multiplier).toInt()
        }
        return Request(match.groupValues[1].isNotBlank(), interval)
    }
}
