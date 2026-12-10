package co.sanaa.agent.core.shorts

/** Text admitted to YouTube. The source TikTok caption is never modified. */
internal object YouTubeLinkPolicy {
    private val url = Regex("(?i)(?:https?://)?(?:www\\.)?[a-z0-9][a-z0-9.-]*\\.[a-z]{2,}(?:/[^\\s]*)?")
    private val linkLine = Regex("(?im)^\\s*(?:Book|Product details|Shop|Link)\\s*:\\s*[^\\n]*$")

    fun clean(text: String, linksEnabled: Boolean): String {
        val hadLink = url.containsMatchIn(text)
        val without = text.replace(linkLine, "").replace(url, "")
            .lines().map { it.trimEnd().trimEnd(':', '·', '-', ' ') }
            .joinToString("\n").replace(Regex("\\n{3,}"), "\n\n").trim()
        val cta = if (without.contains("WhatsApp:", true)) "" else "\nSearch Soko 24 for details."
        return (without + cta + if (linksEnabled && hadLink) "\nhttps://soko24.co" else "").trim()
    }

    fun cleanTitle(text:String):String = text.replace(url,"").trim()

    fun safe(title: String, description: String, comment: String = ""): Boolean {
        val links = url.findAll("$title\n$description\n$comment").map { it.value }.toList()
        return comment.isBlank() && links.size <= 1 && links.all { it.equals("https://soko24.co", true) }
    }
}
