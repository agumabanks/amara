package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** One catalogue for owner selection, samples and production validation. IDs are permanent. */
object AdTemplateRegistry {
    const val SANAA_REVISION = "sanaa-canvas-v4-barlow1"
    data class Template(val id: String, val name: String, val description: String,
                        val collection: String = "Original", val isNew: Boolean = false,
                        val channels: Set<String> = setOf("groups","status","tiktok","youtube")) {
        fun json() = JSONObject().put("id", id).put("name", name).put("description", description)
            .put("collection", collection).put("isNew", isNew)
            .put("artRevision", if (isNew) SANAA_REVISION else "original")
    }
    val sanaa = listOf(
        Template("sanaa-discovery", "Sanaa Discovery", "A bold product poster with a purposeful photographic reveal.", "Sanaa", true),
        Template("sanaa-annotation", "Sanaa Annotation", "A useful drawn mark, clear product identity and a steady offer.", "Sanaa", true),
        Template("sanaa-editorial", "Sanaa Editorial", "An asymmetric product portrait with quiet, deliberate motion.", "Sanaa", true),
    )
    fun isSanaa(id: String) = sanaa.any { it.id == id }
    private val descriptions = mapOf(
        "calm" to "A quiet product composition with generous breathing room.",
        "framed" to "A clear frame around the product and its offer.",
        "split" to "Separate areas for the product and buying information.",
        "studio" to "A clean product stage and a prominent price.",
        "editorial" to "A composed product photograph and a clear headline.",
        "showcase" to "A large photograph that leads the story.",
        "poster" to "Confident lettering and a clear product stage.",
        "gallery" to "A sequence using genuine catalogue photographs.",
        "typography" to "Words lead when scope needs more explanation.",
        "offer-ribbon" to "Confirmed promotion terms with a ribbon treatment.",
        "offer-spotlight" to "A prominent confirmed price offer.",
    )
    fun legacy(channel: String): List<String> = if (channel == "groups")
        SquareAdRotation.DESIGNS + listOf("square-offer-ribbon", "square-offer-spotlight")
        else listOf("editorial", "showcase", "poster", "gallery", "typography", "offer-ribbon", "offer-spotlight")
    fun forChannel(channel: String): List<Template> = legacy(channel).map { id ->
        val short = id.removePrefix("square-")
        Template(id, short.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) },
            descriptions[short].orEmpty(), if (short.startsWith("offer-")) "Offers" else "Original")
    } + sanaa.filter { channel in it.channels }
    fun ids(channel: String) = forChannel(channel).map { it.id }
    fun definitions(channel: String) = JSONArray(forChannel(channel).map(Template::json))
}
