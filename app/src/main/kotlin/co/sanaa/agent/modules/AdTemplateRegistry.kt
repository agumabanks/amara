package co.sanaa.agent.modules

import org.json.JSONArray
import org.json.JSONObject

/** One catalogue for owner selection, samples and production validation. IDs are permanent. */
object AdTemplateRegistry {
    const val SQUARE_REVISION = "square-photo-v2-hero"
    const val PORTRAIT_REVISION = "portrait-art-v3-distinct"
    const val HERO_PORTRAIT_REVISION = "portrait-art-v4"
    const val SANAA_REVISION = "sanaa-canvas-v7-clear-hierarchy"
    internal val heroPortraits = setOf("editorial", "poster", "gallery")
    data class Template(val id: String, val name: String, val description: String,
                        val collection: String = "Original", val isNew: Boolean = false,
                        val channels: Set<String> = setOf("groups","status","tiktok","youtube")) {
        fun json() = JSONObject().put("id", id).put("name", name).put("description", description)
            .put("collection", collection).put("isNew", isNew)
            .put("artRevision", when {
                ProductAdTemplate.fromId(id)?.originalRelease == true -> ProductAdTemplate.ORIGINAL_REVISION
                id == ProductAdTemplate.KINETIC.id -> ProductAdTemplate.FOCUS_REVISION
                ProductAdTemplate.fromId(id) != null -> ProductAdTemplate.REVISION
                isNew -> SANAA_REVISION
                id.startsWith("square-") -> SQUARE_REVISION
                id in heroPortraits -> HERO_PORTRAIT_REVISION
                else -> PORTRAIT_REVISION
            })
    }
    val sanaa = listOf(
        Template("sanaa-discovery", "Sanaa Discovery", "A large product, bold headline and gentle photo reveal.", "Sanaa", true),
        Template("sanaa-annotation", "Sanaa Annotation", "Highlight a verified detail. Keep price and contact visible.", "Sanaa", true),
        Template("sanaa-editorial", "Sanaa Editorial", "Quiet typography and a large catalogue photograph.", "Sanaa", true),
    )
    fun isSanaa(id: String) = sanaa.any { it.id == id }
    private val descriptions = mapOf(
        "calm" to "A large product photo with a quiet offer row.",
        "framed" to "A large product photo inside a fine frame.",
        "split" to "A large product photo with a separate offer panel.",
        "studio" to "A centred product photo and a bold price.",
        "editorial" to "Magazine typography, a quiet price row and a full-width photograph.",
        "showcase" to "A glass offer panel and a large product photograph.",
        "poster" to "Bold lettering and a high-contrast offer above the product.",
        "gallery" to "A large product photo with a strip of real catalogue views when available.",
        "typography" to "Tall bold lettering; product photos or a service brief.",
        "offer-ribbon" to "A price ribbon for a confirmed discount.",
        "offer-spotlight" to "Put a confirmed discount in the spotlight.",
    )
    fun legacy(channel: String): List<String> = if (channel == "groups")
        SquareAdRotation.DESIGNS + listOf("square-offer-ribbon", "square-offer-spotlight")
        else listOf("editorial", "showcase", "poster", "gallery", "typography", "offer-ribbon", "offer-spotlight")
    fun forChannel(channel: String): List<Template> = legacy(channel).map { id ->
        val short = id.removePrefix("square-")
        Template(id, short.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) },
            descriptions[short].orEmpty(), if (short.startsWith("offer-")) "Offers" else "Original")
    } + sanaa.filter { channel in it.channels } + ProductAdTemplate.entries.map {
        Template(it.id, it.label, it.description, if(it.originalRelease) "Original studio" else "Product motion", true)
    }.filter { channel in it.channels }
    fun ids(channel: String) = forChannel(channel).map { it.id }
    fun definitions(channel: String) = JSONArray(forChannel(channel).map(Template::json))
}
