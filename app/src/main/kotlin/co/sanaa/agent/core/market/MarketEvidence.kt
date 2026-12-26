package co.sanaa.agent.core.market

/** Matching is conservative: different model numbers/conditions cannot drive pricing. */
object MarketEvidence {
    private val stop = setOf("the", "for", "and", "with", "new", "brand", "sale", "uganda", "kampala", "original", "used", "refurbished")
    private val words = Regex("[a-z0-9]+")
    private val refurbished = Regex("(?i)\\b(refurbished|renewed)\\b")
    private val used = Regex("(?i)\\b(used|second.hand)\\b")
    private val units = listOf("hour", "day", "week", "month", "year", "kg", "litre", "liter", "piece", "pair", "pack", "dozen")
        .map { Regex("(?i)\\b${it}s?\\b") }

    /** Parse once per catalogue or market row, outside the pairwise comparison. */
    internal class Title(text:String) {
        val original=text.trim()
        val tokens=words.findAll(text.lowercase()).map { it.value }.filter { it.length>1 && it !in stop }.toSet()
        val models=tokens.filter { word -> word.any(Char::isDigit) }.toSet()
        val condition=when {
            refurbished.containsMatchIn(text) -> "refurbished"
            used.containsMatchIn(text) -> "used"
            else -> "new_or_unspecified"
        }
        val terms=units.indices.filter { units[it].containsMatchIn(text) }
    }

    fun comparable(ours:String,theirs:String):Boolean = comparable(Title(ours),Title(theirs))

    internal fun comparable(a:Title,b:Title):Boolean {
        if(a.tokens.size<2 || b.tokens.size<2)return a.original.equals(b.original,true)
        if(a.models!=b.models || a.condition!=b.condition || a.terms!=b.terms)return false
        val common=a.tokens.count { it in b.tokens }
        return common.toDouble() / (a.tokens.size+b.tokens.size-common) >= 0.6
    }
}
