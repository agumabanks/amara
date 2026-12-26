package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** A precise price lookup, not a model-outage acknowledgement or inferred order. */
internal object CataloguePriceReply {
    private val priceQuestion=Regex("(?i)^(?:(?:hi|hello)[,!. ]+)?(?:please )?(?:how much (?:is|are|does|for)|what(?:'s| is| are) (?:the )?(?:price|cost)|(?:price|cost) (?:of|for))\\b")
    private val additionalRequest=Regex("(?i)\\b(deliver|delivery|discount|deposit|payment|refund|tomorrow|today|available|stock|actually|instead|change|correct|order|ordered|paid|quote|quotation)\\b")
    private val nounFirstPrice=Regex("(?i)^what(?:'s| is| are) (?:the )?[^?!.]{1,100} (?:price|cost)[?!. ]*$")
    private val row=Regex("^(.+) — ((?:From )?UGX ([0-9,]+)(?: / ([^\\n]{1,20}))?)$")
    private val rangeQuestion=Regex("(?i)^(?:(?:hi|hello)[,!. ]+)?(?:what do you (?:sell|offer)|show me (?:your |the )?catalogue|what have you got)[?!. ]*$")
    private val ignored=setOf("hi","hello","please","how","much","is","are","does","what","the","price","cost","of","for","a","an","it","this","that","your","one")
    fun candidate(message:String):Boolean=message.length<=240 && (priceQuestion.containsMatchIn(message.trim()) || nounFirstPrice.matches(message.trim()) || rangeQuestion.matches(message.trim())) &&
        !additionalRequest.containsMatchIn(message) && message.count {it=='?'}<=1
    fun response(message:String,catalogue:List<String>,stage:ConversationStage):JSONObject? {
        if(!candidate(message))return null
        fun words(value:String)=Regex("[a-z0-9]+").findAll(value.lowercase(java.util.Locale.ROOT))
            .map {it.value}.filter {it !in ignored}.map {it.removeSuffix("s")}.filter {it !in ignored}.toSet()
        val requested=words(message)
        // Pronouns do not identify an offering, and a model number/colour must match too.
        if(requested.isEmpty() && !rangeQuestion.matches(message.trim()))return null
        val entries=catalogue.distinct().mapNotNull {raw -> row.matchEntire(raw)?.let {
            if(it.groupValues[3].replace(",", "").toLongOrNull()?.let {p->p>0}!=true)null
            else Triple(it.groupValues[1],it.groupValues[2],raw)
        }}
        if(rangeQuestion.matches(message.trim()) && entries.isNotEmpty()) {
            val distinct=entries.groupBy {it.first.lowercase()}.filterValues {it.size==1}.values.map {it.single()}.take(4)
            if(distinct.isEmpty())return null
            val text="Here are a few options from our catalogue:\n"+distinct.joinToString("\n") {"• "+it.third}+"\n\nWhat would you like help with?"
            return structured(text,ConversationStage.DISCOVERY,"Customer requested the range; provided a few current catalogue examples, not a complete inventory.")
        }
        val matched=entries.filter {words(it.first).containsAll(requested)}
        val rest=priceQuestion.find(message.trim())?.let {message.trim().substring(it.range.last+1).trim()
            .replace(Regex("(?i)^(?:(?:of|for|the)\\s+)+"),"")}.orEmpty()
        val leading=Regex("(?i)^(\\d{1,4}|two|three|four|five|six|seven|eight|nine|ten)\\s+").find(rest)?.groupValues?.get(1)
        if(matched.isNotEmpty() && leading!=null && matched.any {
            !it.first.startsWith("$leading ",true) || words(it.first)!=requested
        })return null

        if(matched.isEmpty()) {
            val prefix=priceQuestion.find(message.trim()) ?: return null
            val remaining=message.trim().substring(prefix.range.last+1).trim().replace(Regex("(?i)^(?:(?:of|for|the)\\s+)+"),"")
            val quantity=Regex("(?i)^(\\d{1,4}|two|three|four|five|six|seven|eight|nine|ten)\\s+(.+?)[?!. ]*$").matchEntire(remaining) ?: return null
            val count=quantity.groupValues[1].toIntOrNull() ?: listOf("two","three","four","five","six","seven","eight","nine","ten").indexOf(quantity.groupValues[1].lowercase()).let {if(it<0)0 else it+2}
            if(count !in 2..1000)return null
            val nouns=words(quantity.groupValues[2]);if(nouns.isEmpty())return null
            val entry=entries.filter {words(it.first).containsAll(nouns)}.singleOrNull() ?: return null
            if(entry.second.startsWith("From "))return null
            val unit=row.matchEntire(entry.third)!!.groupValues[3].replace(",","").toLongOrNull() ?: return null
            val total=try {Math.multiplyExact(unit,count.toLong())}catch(_:ArithmeticException){return null}
            return structured("Catalogue total for $count × ${entry.first}: UGX ${String.format(java.util.Locale.US,"%,d",total)}. Listed price: ${entry.second}.",
                stage,"Customer requested a quantity price; calculated the total from one exact current catalogue offering without confirming stock or an order.")
        }
        if(matched.isEmpty() || matched.size>3 || matched.groupBy {it.first.lowercase()}.any {it.value.size>1})return null
        val reply=if(matched.size==1)matched.single().third+"."
            else matched.joinToString("; ") {it.third}+". Which one did you mean?"
        return structured(reply,stage,"Customer asked the catalogue price; the exact matching current offering prices were provided.",matched.size>1)
    }
    private fun structured(reply:String,stage:ConversationStage,summary:String,ambiguous:Boolean=false):JSONObject =
        JSONObject().put("messages",JSONArray().put(reply)).put("stage",stage.name)
            .put("summary",summary)
            .put("conversation_intent","NEW_INQUIRY").put("next_step",if(!ambiguous)"Await the customer's next question or choice" else "Identify the customer's intended offering")
            .put("escalate",false).put("escalation_reason","")
}
