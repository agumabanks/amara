package co.sanaa.agent.modules

/** Narrow proof for preprinted wording; generic/custom stamps require no inferred word. */
object StampPhotoWording {
    private val words = setOf("COPY", "APPROVED", "PAID", "RECEIVED", "CANCELLED", "VOID", "URGENT", "DRAFT", "CONFIDENTIAL", "ORIGINAL")
    private fun tokens(text: String) = text.uppercase(java.util.Locale.ROOT)
        .split(Regex("[^A-Z]+" )).filter { it.isNotBlank() }.toSet()
    fun known(word: String) = word in words
    fun expected(title: String): String? {
        val tokens = tokens(title)
        if("STAMP" !in tokens || "CUSTOM" in tokens || "CUSTOMIZED" in tokens || "PERSONALISED" in tokens) return null
        return tokens.intersect(words).singleOrNull()
    }
    fun matches(expected: String, photoText: String): Boolean = known(expected) &&
        tokens(photoText).intersect(words) == setOf(expected)
}
