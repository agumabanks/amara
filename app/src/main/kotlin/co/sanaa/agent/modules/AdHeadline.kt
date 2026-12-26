package co.sanaa.agent.modules

class AdHeadlineUnavailable : IllegalArgumentException("A clear two- or three-word product headline is required before creating this ad")

/** A headline must identify the offering before it tries to attract attention. */
object AdHeadline {
    private val productNames = listOf("self-inking stamp", "business cards", "business card", "date stamp", "rubber stamp",
        "solar water pump", "water pump", "company stamp", "logo design", "graphic design", "web design", "website design",
        "swimming goggles", "smiggle backpack", "gym bag",
        "banner printing", "flyer printing", "poster printing", "receipt books", "invoice books",
        // Exact offering nouns from repeated rejected Sanaa Media catalogue items.
        "stamp ink refill", "product labels",
        "t-shirt printing", "office chair", "face masks", "company flag", "event badges", "name tags",
        // Grounded footwear identities observed in the signed catalogue. Match
        // complete source phrases; never invent an adjective or drop smart/model distinctions.
        "suede comfort clogs", "leather beach sandals", "leather sneakers", "low-top sneakers", "canvas sneakers",
        "school shoes", "running shoes", "sports shoes", "casual shoes", "ankle boots", "hiking shoes", "climbing shoes", "dress shoes", "formal shoes", "leather shoes", "canvas shoes",
        "martin boots", "ankle boot", "calm mule", "calm slide", "foam rnr", "nike dunk low")
    private val serviceProductNames = listOf("number stamps", "fabric stamps", "social media management",
        "mobile app development", "business email setup", "outdoor billboard design", "ui/ux design",
        "menu design", "certificate design", "branded chef coats", "chef coats")
    private fun words(value: String) = Regex("[\\p{L}\\p{N}]+(?:-[\\p{L}\\p{N}]+)*")
        .findAll(value.lowercase()).map { it.value }.toList()
    private fun product(title: String, includeServices: Boolean = true) =
        (productNames + if (includeServices) serviceProductNames else emptyList()).firstOrNull { phrase ->
        Regex("(?i)(?<![\\p{L}\\p{N}])${Regex.escape(phrase)}(?![\\p{L}\\p{N}])").containsMatchIn(title)
    }
    private val footwearBrands = listOf("nike", "adidas", "puma", "converse", "crocs", "jordan")
    private val distinctions = listOf("smart", "nfc", "digital", "wireless", "rechargeable")
    /** Only for explicitly replaying an older creative brief, never new headline planning. */
    fun historicalFallback(title:String):String = try { fallback(title,product(title,includeServices=false)) } catch (_:AdHeadlineUnavailable) {
        title.replace(Regex("\\s+")," ").trim().takeIf { it.length in 3..140 && words(it).size in 1..18 }
            ?: throw AdHeadlineUnavailable()
    }
    fun fallback(title: String): String = fallback(title,product(title))
    private fun fallback(title: String, noun: String?): String {
        val tokens = words(title)
        val chosen = if (noun != null) {
            val modifier = distinctions.firstOrNull { it in tokens && it !in words(noun) }
            val footwear = words(noun).any { it in setOf("shoes","sneakers","sandals","boots","clogs","slide","mule") }
            val brand = footwearBrands.firstOrNull { footwear && it in tokens && it !in words(noun) }
            when {
                modifier != null && words(noun).size == 2 -> "$modifier $noun"
                brand != null && words(noun).size == 2 -> "$brand $noun"
                else -> noun
            }
        } else if (tokens.size in 2..3 && title.length<=40) tokens.joinToString(" ") else {
            throw AdHeadlineUnavailable()
        }
        return chosen.split(' ').joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
    }
    fun validated(title: String, candidate: String): String? {
        val clean = candidate.replace(Regex("\\s+"), " ").trim()
        val tokens = words(clean)
        if (clean.length !in 3..40 || tokens.size !in 2..3 || clean.split(' ').size !in 2..3) return null
        val source = words(title).toSet()
        val selected = tokens.toSet()
        if (!source.containsAll(selected)) return null
        val noun = product(title)
        // Keep the complete product phrase and source-grounded specifics.
        // Generic sales adjectives cannot substitute for the product identity.
        if (noun != null) {
            val identity = words(noun)
            if (tokens.windowed(identity.size).none { it == identity }) return null
            val padding = tokens.filter { it !in identity && it !in distinctions }
            if (padding.any { it in setOf("sanaa","premium","best","quality","custom","new","professional","original") }) return null
        }
        val required = noun?.let(::words)?.toSet()
        if (required != null && !selected.containsAll(required)) return null
        // The final catalogue word is often a colour, size or marketing suffix, not
        // the offering noun. Groq chooses the identity from the complete title.
        if (selected.all { it in setOf("premium","best","quality","custom","sanaa","new","professional") }) return null
        val modifier = distinctions.firstOrNull { it in source }
        if (modifier != null && (required?.size ?: 2) < 3 && modifier !in selected) return null
        return clean
    }
}
