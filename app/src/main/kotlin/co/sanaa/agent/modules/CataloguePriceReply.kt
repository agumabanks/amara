package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A precise price lookup, not a model-outage acknowledgement or inferred order. */
internal object CataloguePriceReply {
    private val priceQuestion=Regex("(?i)^(?:(?:hi|hello)[,!. ]+)?(?:please )?(?:how much (?:is|are|does)|what(?:'s| is| are) (?:the )?(?:price|cost)|(?:price|cost) (?:of|for))\\b")
    private val additionalRequest=Regex("(?i)\\b(deliver|delivery|discount|deposit|payment|refund|tomorrow|today|available|stock|actually|instead|change|correct|order|ordered|paid|quote|quotation)\\b")
    private val nounFirstPrice=Regex("(?i)^what(?:'s| is| are) (?:the )?[^?!.]{1,100} (?:price|cost)[?!. ]*$")
    private val row=Regex("^(.+) — ((?:From )?UGX ([0-9,]+))$")
    private val ignored=setOf("hi","hello","please","how","much","is","are","does","what","the","price","cost","of","for","a","an","it","this","that","your","one")
    fun candidate(message:String):Boolean=message.length<=240 && (priceQuestion.containsMatchIn(message.trim()) || nounFirstPrice.matches(message.trim())) &&
        !additionalRequest.containsMatchIn(message) && message.count {it=='?'}<=1
    fun response(message:String,catalogue:List<String>,stage:ConversationStage):JSONObject? {
        if(!candidate(message))return null
        fun words(value:String)=Regex("[a-z0-9]+").findAll(value.lowercase(java.util.Locale.ROOT))
            .map {it.value}.filter {it !in ignored}.map {it.removeSuffix("s")}.filter {it !in ignored}.toSet()
        val requested=words(message)
        // Pronouns do not identify an offering, and a model number/colour must match too.
        if(requested.isEmpty())return null
        val entries=catalogue.distinct().mapNotNull {raw -> row.matchEntire(raw)?.let {
            if(it.groupValues[3].replace(",", "").toLongOrNull()?.let {p->p>0}!=true)null
            else Triple(it.groupValues[1],it.groupValues[2],raw)
        }}
        val matched=entries.filter {words(it.first).containsAll(requested)}
        if(matched.isEmpty() || matched.size>3 || matched.groupBy {it.first.lowercase()}.any {it.value.size>1})return null
        val reply=if(matched.size==1)matched.single().third+"."
            else matched.joinToString("; ") {it.third}+". Which one did you mean?"
        return JSONObject().put("messages",JSONArray().put(reply)).put("stage",stage.name)
            .put("summary","Customer asked the catalogue price; the exact matching current offering prices were provided.")
            .put("conversation_intent","NEW_INQUIRY").put("next_step",if(matched.size==1)"Await the customer's next question or choice" else "Identify the customer's intended offering")
            .put("escalate",false).put("escalation_reason","")
    }
}
