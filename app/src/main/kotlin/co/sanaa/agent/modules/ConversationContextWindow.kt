package co.sanaa.agent.modules

import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.TrustedContent

/** Keep the newest visible corrections, rather than chopping the end off a long chat. */
object ConversationContextWindow {
    /** Keep a longer conversational run without letting pasted text crowd out recent turns. */
    fun renderRecent(messages: List<co.sanaa.agent.core.ChatMessage>, zone: java.time.ZoneId): String {
        val selected=mutableListOf<String>()
        var remaining=12_000
        for(message in messages.asReversed()) {
            val line="${java.time.Instant.ofEpochMilli(message.timestamp).atZone(zone)} ${message.direction}: " +
                TrustedContent.message(Redactor.redact(message.text)).render()
            if(line.length+1>remaining) break
            selected.add(line);remaining-=line.length+1
        }
        return selected.asReversed().joinToString("\n")
    }

    /** Compare the complete draft input, before truncation/redaction can hide a correction. */
    fun unchangedBeforeSend(draftedFrom: String, current: String): Boolean =
        draftedFrom.isNotBlank() && draftedFrom == current

    fun renderVisible(value: String): String {
        val redacted=Redactor.redact(value)
        val limit=TrustedContent.MAX_UNTRUSTED_CHARS
        val lines=mutableListOf<String>()
        var used=0
        for(line in redacted.lines().asReversed()) {
            if(used+line.length+(if(lines.isEmpty()) 0 else 1)>limit) {
                if(lines.isEmpty()) lines.add(line.takeLast(limit))
                break
            }
            lines.add(line); used+=line.length+(if(lines.size>1) 1 else 0)
        }
        return TrustedContent.screen(lines.asReversed().joinToString("\n")).render()
    }
}
