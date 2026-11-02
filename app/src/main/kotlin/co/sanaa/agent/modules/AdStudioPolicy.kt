package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import org.json.JSONArray
import org.json.JSONObject

/** Owner choices for NEW creatives. Publication payloads retain their original brief. */
object AdStudioPolicy {
    val channels=linkedMapOf("groups" to "WhatsApp groups","status" to "WhatsApp Status","tiktok" to "TikTok","youtube" to "YouTube Shorts")
    val portraitTemplates=listOf("editorial","showcase","poster","gallery","typography")
    fun templates(channel:String)=if(channel=="groups")SquareAdRotation.DESIGNS else portraitTemplates
    val optionalFields=listOf("showPrice","showPhone","showLink","showDescription","showHook","showLocation")
    fun defaults(channel:String)=JSONObject().put("enabled",true).put("templates",JSONArray(templates(channel)))
        .put("theme","automatic").also { row -> optionalFields.forEach { row.put(it,true) } }
    fun validate(channel:String,input:JSONObject):JSONObject {
        require(channel in channels) {"Unknown ad channel"}
        require(input.keys().asSequence().all {it in optionalFields+listOf("enabled","templates","theme")}) {"Unknown ad option"}
        val result=defaults(channel)
        (optionalFields+"enabled").forEach {key ->
            if(input.has(key)) {require(input.get(key) is Boolean) {"Invalid $key"};result.put(key,input.getBoolean(key))}
        }
        if(input.has("templates")) {
            val a=input.getJSONArray("templates");require(a.length()<=templates(channel).size)
            val selected=(0 until a.length()).map {a.getString(it)}
            require(selected.distinct().size==selected.size && selected.all {it in templates(channel)}) {"Unknown or duplicate template"}
            result.put("templates",JSONArray(selected))
        }
        require(!result.getBoolean("enabled") || result.getJSONArray("templates").length()>0) {"Enable at least one template or pause this channel"}
        val theme=input.optString("theme","automatic");require(theme in setOf("automatic","light","dark"));result.put("theme",theme)
        require(result.getBoolean("showPhone") || result.getBoolean("showLink")) {"Keep a phone or shopping link so customers can respond"}
        return result
    }
    fun visible(ad:AmaraAdSpec,key:String)=ad.studio?.optBoolean(key,true) ?: true
    private val money=Regex("(?i)(?:from\\s+)?(?:UGX|USH|UShs?|USD|KES|TZS|EUR|GBP|[$€£])\\s*[0-9][0-9, .]*(?:/\\s*[A-Za-z]+)?")
    fun withoutPrices(text:String)=text.replace(money,"").replace(Regex("[ \\t]{2,}")," ").trim().trim('—','-',' ')
    fun apply(ad:AmaraAdSpec,listing:SokoListing,channel:String,scope:String,revision:Long,options:JSONObject,template:String):AmaraAdSpec {
        require(scope.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")) && revision>=0)
        val row=validate(channel,options)
        check(row.getBoolean("enabled")) {"Ad Studio has paused ${channels[channel]}"}
        require(template in (0 until row.getJSONArray("templates").length()).map {row.getJSONArray("templates").getString(it)})
        val phone=ad.whatsapp.takeIf {row.getBoolean("showPhone")}
        require(row.getBoolean("showLink") || phone!=null) {"This offering has no public phone; keep its shopping link enabled"}
        fun clean(value:String)=if(row.getBoolean("showPrice"))value else withoutPrices(value)
        val brief=ad.motion?.let {m -> m.copy(direction=if(template=="typography")"kinetic" else m.direction,
            hook=clean(m.hook).ifBlank {ad.headline},
            detail=if(!row.getBoolean("showDescription") || !row.getBoolean("showPrice") && m.detailSource=="price")
                "Ask us about this offering." else clean(m.detail).ifBlank {"Ask us about this offering."},
            question=clean(m.question).ifBlank {"How may we help?"},
            detailSource=if(!row.getBoolean("showPrice") && m.detailSource=="price")"description" else m.detailSource,
            design=when(template){"showcase"->"spotlight";"poster"->"split";"gallery"->"gallery";"typography"->"typography";else->"orbit"}) }
        val metadata=JSONObject(row.toString()).put("scope",scope).put("channel",channel).put("revision",revision)
        return ad.copy(headline=clean(ad.headline).ifBlank {clean(listing.title).take(80)},
            price=if(row.getBoolean("showPrice"))ad.price else "",whatsapp=phone,
            attentionHook=if(row.getBoolean("showHook"))clean(ad.attentionHook) else "",
            template=template,background=when(row.getString("theme")){"dark"->1;"light"->0;else->ad.background},
            motion=brief,studio=metadata).also {require(it.headline.isNotBlank() && it.brand.isNotBlank()) {"Business and offering names are required"}}
    }
    fun caption(ad:AmaraAdSpec,listing:SokoListing,channel:String):String = buildString {
        if(visible(ad,"showHook"))ad.attentionHook.takeIf(String::isNotBlank)?.let {appendLine(it);appendLine()}
        appendLine(listing.title.let {if(visible(ad,"showPrice"))it else withoutPrices(it)}.take(100))
        if(visible(ad,"showPrice"))appendLine(ad.price)
        if(visible(ad,"showDescription"))OfferingEvidence.fact(listing,90).let {
            if(visible(ad,"showPrice"))it else withoutPrices(it)
        }.takeIf(String::isNotBlank)?.let {appendLine(it)}
        appendLine();appendLine(ad.brand)
        appendLine(AttentionAdCopy.question(listing).let {if(visible(ad,"showPrice"))it else withoutPrices(it)})
        ad.whatsapp?.let {appendLine("WhatsApp: $it")}
        if(visible(ad,"showLink"))TikTokProductContent.shoppingUrl(listing)?.let {appendLine(it)}
        if(channel !in setOf("groups","status"))append(TikTokProductContent.hashtags(ad,
            if(visible(ad,"showLocation"))listing.raw.optString("shop_address") else "").joinToString(" "))
    }.trim()
}
