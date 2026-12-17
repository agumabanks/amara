package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.ProductAdTemplate.*

internal object ProductDirection {
    private val school = Regex("""(?i)\b(school|backpack|schoolbag|pencil case)\b""")
    private val fitness = Regex("""(?i)\b(athletes?|sports?|swim\w*|running|gym|football|fitness|sneakers?)\b""")
    private val watch = Regex("""(?i)\b(watch|wristwatch|jewellery|jewelry|perfume)\b""")
    private val tech = Regex("""(?i)\b(phone|smartphone|iphone|android|laptop|tablet|headphones?)\b""")
    private val dining = Regex("""(?i)\b(food|restaurant|meal|lunch|dinner|pizza|burger|coffee|bakery)\b""")

    data class PhotoProfile(val ratio:Float, val brightness:Int, val hue:Float,
                            val saturation:Float, val texture:Float, val shortSide:Int) {
        // Shape and light are tie-breakers. A busy seller composition benefits
        // from quiet typography, even when there are several available angles.
        fun score(style:ProductAdTemplate):Double {
            val warm=saturation>.22f && (hue<62f || hue>310f)
            val cool=saturation>.22f && hue in 165f..260f
            val quiet=texture>.59f || shortSide<400
            return when(style) {
                BRIGHT -> if (quiet || ratio>1.45f) 2.0 else 0.0
                FROSTED -> if (quiet && brightness>145) 2.0 else 0.0
                ORBIT -> (if (cool || brightness<105) 2.0 else 0.0)+(if (ratio<.87f) 1 else 0)
                PRISM -> (if (warm || brightness>165) 2.0 else 0.0)+(if (ratio in .85f..1.25f) 1 else 0)
                MIDNIGHT -> if(brightness<90 && !quiet) 1.5 else 0.0
                SPORT, KINETIC -> if (quiet) -1.5 else 0.0
                PURE, HALO, DIAGONAL -> 0.0
                DEPTH -> if(!quiet && ratio>1.25f) 1.0 else 0.0
            }
        }
    }

    /** Only score enabled artwork before binding. Never substitute another shop's results. */
    fun ranked(listing: SokoListing, channel: String, choices: List<String>,
               past: Map<String, Double> = emptyMap(), photo: PhotoProfile? = null): List<String> {
        val audience = listing.raw.optString("target_audience")
        val key = listing.title + " " + listing.category
        val favoured = when {
            watch.containsMatchIn(key) -> listOf(MIDNIGHT, PRISM, DEPTH)
            school.containsMatchIn(key) -> listOf(FROSTED, BRIGHT, KINETIC)
            tech.containsMatchIn(key) -> listOf(ORBIT, DEPTH, MIDNIGHT)
            dining.containsMatchIn(key) -> listOf(BRIGHT, DEPTH, KINETIC)
            fitness.containsMatchIn(key) -> listOf(SPORT, KINETIC, MIDNIGHT)
            channel != "tiktok" && listing.raw.optString("offering_type") == "SERVICE" -> listOf(KINETIC, BRIGHT, PRISM)
            else -> emptyList()
        }
        val multiple = (listing.raw.optJSONArray(StudioCatalogue.GALLERY)?.length() ?: 0)>1 || listing.photoCount > 1 || (listing.raw.optJSONArray("gallery_urls")?.length() ?: 0) > 1
        return choices.sortedByDescending { id ->
            val t = ProductAdTemplate.fromId(id) ?: return@sortedByDescending 0.0
            val affinity = favoured.indexOf(t).let { if (it < 0) 0 else 6 - it * 2 }
            val placement = when (channel) {
                "groups", "status" -> if (t in listOf(BRIGHT, FROSTED, MIDNIGHT)) 1 else 0
                "tiktok" -> if (t in listOf(SPORT, ORBIT)) 1 else 0
                else -> if (t in listOf(KINETIC, SPORT, ORBIT)) 1 else 0
            }
            val target = when {
                Regex("(?i)children|kids|students|parents").containsMatchIn(audience) && t in listOf(FROSTED, BRIGHT) -> 3
                fitness.containsMatchIn(audience) && t == SPORT -> 3
                Regex("(?i)business|professional").containsMatchIn(audience) && t in listOf(MIDNIGHT, BRIGHT) -> 2
                else -> 0
            }
            affinity + placement + target + (photo?.score(t) ?: 0.0) + (if (multiple && t == FROSTED) 1 else 0) +
                (past[id] ?: 0.0).coerceIn(-3.0, 3.0)
        }
    }

    /** Keep the item name separate from the invitation. No attributes inferred from pixels. */
    data class Copy(val headline: String, val identity: String, val detail: String)
    fun copy(title: String, detail: String, allowHook: Boolean, service: Boolean): Copy {
        val name = title.trim().replace(Regex("\\s+"), " ")
        require(name.isNotEmpty())
        val hook = if (!allowHook || service) "" else when {
            Regex("(?i)\\bdoctor.?s? kit\\b").containsMatchIn(name) &&
                Regex("(?i)\\btoy\\b|\\bplay\\b").containsMatchIn("$name $detail") -> "Let’s play doctor."
            Regex("(?i)\\bswimming goggles\\b").containsMatchIn(name) -> "Dive in."
            Regex("(?i)\\bgym bag\\b").containsMatchIn(name) -> "Pack for the gym."
            school.containsMatchIn(name) && !Regex("(?i)hiking|travel|laptop").containsMatchIn(name) -> "Back to school."
            watch.containsMatchIn(name) && name.contains("watch", true) -> "Your time."
            Regex("(?i)\\b(meal|lunch|dinner|pizza|burger)\\b").containsMatchIn(name) -> "What’s for today?"
            tech.containsMatchIn(name) && !school.containsMatchIn(name) -> "Take a closer look."
            else -> ""
        }
        // A catalogue may put colour and size ahead of the collection and brand.
        // Reorder only matched words, leaving the full variant available in the detail beat.
        val collection = Regex("""(?i)^(?:pink|red|blue|green|black|white) ([\p{L}]+ [+/&] [\p{L}]+) (?:big|large|small) ([\p{L}]+) (backpack)$""")
            .matchEntire(name)
        val identity = collection?.let { "${it.groupValues[2]} ${it.groupValues[1]} ${it.groupValues[3]}" } ?: name
        val fact = if (collection != null && detail.isBlank()) name else detail
        if (hook.isNotEmpty() && identity.length <= 56) return Copy(hook, identity, fact)
        if (name.length <= 32) return Copy(name, "", fact)
        val short = try { AdHeadline.fallback(name) } catch (_: AdHeadlineUnavailable) { "" }
        val parts = name.split(Regex("""\s+(?:[—–-]|\|)\s+"""), limit = 2)
        return when {
            short.isNotBlank() && short.length <= 32 -> Copy(short, name, fact)
            parts.size == 2 && parts.first().length <= 32 -> Copy(parts.first(), parts.last(), fact)
            else -> {
                val words = name.split(' ')
                val split = (1 until words.size).lastOrNull { words.take(it).joinToString(" ").length <= 32 }
                if (split == null) Copy(name, "", fact)
                else Copy(words.take(split).joinToString(" "), words.drop(split).joinToString(" "), fact)
            }
        }
    }

    /** Preserve catalogue phrases. Never strand a parenthesis, unit or final word. */
    fun display(title: String, hooks: Boolean, service: Boolean): Copy {
        val name = title.trim().replace(Regex("\\s+"), " ")
        val parenthetical = Regex("""^(.{3,42})\s+\(([^()]{3,48})\)$""").matchEntire(name)
        if (parenthetical != null) return Copy(parenthetical.groupValues[1],parenthetical.groupValues[2],"")
        val split = name.split(Regex("""\s+(?:[—–]|\|)\s+"""),limit=2)
        if (split.size==2 && split.first().length in 3..38 && split.last().length in 3..54)
            return Copy(split.first(),split.last(),"")
        val proposed = copy(name,"",hooks,service)
        if (!service && proposed.identity.isNotBlank() && proposed.identity.length<=48 &&
            !name.startsWith(proposed.headline,true) && proposed.headline.endsWith('.')) return proposed
        return Copy(name,"","")
    }

    data class Price(val amount: String, val unit: String)
    fun price(source: String): Price {
        val parts = AdPriceDisplay.parts(source)
        if (!parts.amount.matches(Regex("""[\d,]+/="""))) return Price(source, "")
        val label = listOf(parts.qualifier, "UGX", parts.amount.removeSuffix("/=")).filter(String::isNotBlank)
        return Price(label.joinToString(" "), parts.unit.replace(Regex("^/\\s*"), "per "))
    }
}
