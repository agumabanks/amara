package co.sanaa.agent.core.market

/** Matching is conservative: different model numbers/conditions cannot drive pricing. */
object MarketEvidence {
    private val stop = setOf("the", "for", "and", "with", "new", "brand", "sale", "uganda", "kampala", "original", "used", "refurbished")
    private fun tokens(text: String) = Regex("[a-z0-9]+").findAll(text.lowercase()).map { it.value }.filter { it.length > 1 && it !in stop }.toSet()
    fun comparable(ours: String, theirs: String): Boolean {
        val a = tokens(ours); val b = tokens(theirs)
        if (a.size < 2 || b.size < 2) return ours.trim().equals(theirs.trim(), true)
        val modelsA = a.filter { word -> word.any(Char::isDigit) }.toSet()
        val modelsB = b.filter { word -> word.any(Char::isDigit) }.toSet()
        if (modelsA != modelsB) return false
        fun condition(text: String): String = when {
            Regex("(?i)\\b(refurbished|renewed)\\b").containsMatchIn(text) -> "refurbished"
            Regex("(?i)\\b(used|second.hand)\\b").containsMatchIn(text) -> "used"
            else -> "new_or_unspecified"
        }
        if (condition(ours) != condition(theirs)) return false
        val units = listOf("hour", "day", "week", "month", "year", "kg", "litre", "liter", "piece", "pair", "pack", "dozen")
        fun terms(text: String) = units.filter { Regex("(?i)\\b${it}s?\\b").containsMatchIn(text) }.toSet()
        if (terms(ours) != terms(theirs)) return false
        return a.intersect(b).size.toDouble() / a.union(b).size >= 0.6
    }
}
