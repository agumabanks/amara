package co.sanaa.agent.modules

import co.sanaa.agent.core.Redactor
import co.sanaa.agent.core.TrustedContent

/** Keep the newest visible corrections, rather than chopping the end off a long chat. */
object ConversationContextWindow {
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
