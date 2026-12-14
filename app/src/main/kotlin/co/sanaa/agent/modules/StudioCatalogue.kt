package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.growth.MarketGrowthReview
import org.json.JSONArray
import org.json.JSONObject

/** Rebuild the edit from public listing fields at preparation and again at
 * dispatch. The older gallery projection remains unchanged for existing ads. */
internal object StudioCatalogue {
    const val DETAILS = "studio_details"
    const val GALLERY = "studio_gallery_urls"
    const val MAX_SHOTS = 24
    private val dimensions = Regex("""(?i)\b(L|W|H|length|width|height|depth)\s*[:=]?\s*(\d{1,4}(?:\.\d{1,3})?)\s*("|″|inches\b|in\b|cm\b|mm\b)""")
    private val fields = Regex("""(?i)^(material|fabric|colour|color|size|capacity|finish|dimensions|length|width|height|format|resolution|weight|includes|deliverables|pages|compatibility|storage|memory|screen|battery|display|fit|flavour|flavor|serves)\s*[:–-]\s*(.+)$""")
    private val unsafe = Regex("""(?i)(?:https?://|www\.|[\w.-]+\.[a-z]{2,}\b|@|[+]?(\d[ -]?){8,}|[€$£]|[#<>]|\b(ugx|ush|kes|usd|gbp|eur|tzs|shs|whatsapp|call|order now|discount|stock|supplier|guarantee\w*|delivery|turnaround|price\w*|cheapest|best|free|limited|unbeatable|perfect|premium)\b|/=)""")

    fun gallery(listing:SokoListing):List<String> {
        val raw=listing.raw.optJSONArray(GALLERY) ?: listing.raw.optJSONArray("gallery_urls") ?: JSONArray()
        val urls=buildList {
            listing.imageUrl?.let { add(it.trim()) }
            for(i in 0 until raw.length()) add(raw.optString(i).trim())
        }.distinct().filter { url ->
            runCatching { java.net.URI(url).let {
                it.scheme in setOf("https","http") && !it.host.isNullOrBlank() && it.userInfo==null
            } }.getOrDefault(false) && !CatalogueVisualReview.unsuitableView(listing.title,url)
        }
        require(urls.size<=MAX_SHOTS) { "Too many views for a readable 30-second ad. Review the catalogue gallery." }
        return urls
    }

    /** Keep units attached, avoid unsupported benefits and omit sales boilerplate,
     * private contacts and free-text turnaround promises. Never paraphrase specs. */
    fun details(listing:SokoListing, options:JSONObject):List<String> {
        if(!options.optBoolean("showDescription",true)) return emptyList()
        val lines=listing.description.split(Regex("""(?i)</?(?:p|li|br|h[1-6]|div|tr)\b[^>]*>|\r?\n"""))
            .map { MarketGrowthReview.plainText(it).trim() }.filter(String::isNotEmpty)
        val facts=linkedSetOf<String>()
        val name=listing.title.trim()
        for(line in lines) {
            if(line.startsWith("Supplier",true) || unsafe.containsMatchIn(line)) continue
            val measures=dimensions.findAll(line).toList()
            if(measures.size in 2..4 && measures.map { it.groupValues[1].lowercase() }.distinct().size==measures.size &&
                line.substringBefore(measures.first().value).trim(' ','(').let { it.isBlank() || it.equals("Dimensions:",true) }) {
                for(m in measures) {
                    val label=when(m.groupValues[1].lowercase()) {
                        "l","length" -> "Length"
                        "w","width" -> "Width"
                        "h","height" -> "Height"
                        else -> "Depth"
                    }
                    val unit=when(val value=m.groupValues[3].lowercase()) {
                        "cm","mm" -> " "+value
                        else -> "″"
                    }
                    facts.add(label+"  "+m.groupValues[2]+unit)
                }
                continue
            }
            val field=fields.matchEntire(line)
            if(field!=null && line.length<=54) facts.add(field.groupValues[1]+"  "+field.groupValues[2])
            if (listing.raw.optString("offering_type")=="SERVICE" && line.startsWith(name,true)) {
                val rest=line.drop(name.length).trim()
                if(rest.startsWith("—") || rest.startsWith("–")) {
                    val parts=rest.drop(1).split(',').map { it.trim().trimEnd('.') }
                    if(parts.size in 2..8 && parts.all { it.length in 2..28 && it.all { c -> c.isLetter() || c in " &-" } }) {
                        val scope=if(name.endsWith(" Pack",true)) "In the pack" else "Service details"
                        parts.forEach { facts.add(scope+"  "+it.replaceFirstChar(Char::uppercaseChar)) }
                    }
                }
            }
        }
        val fallback=OfferingEvidence.fact(listing,90)
        if(facts.isEmpty() && fallback.isNotBlank() && !unsafe.containsMatchIn(fallback)) facts.add(fallback)
        return facts.filter { it.none(Char::isISOControl) && !it.equals(name,true) }.distinctBy { it.lowercase() }.take(8)
    }
}
