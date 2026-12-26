package co.sanaa.agent.actions

import co.sanaa.agent.modules.AdStudioPolicy
import co.sanaa.agent.modules.AdTemplateRegistry
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.ProductAdTemplate
import co.sanaa.agent.modules.ProductPhotoCrops
import co.sanaa.agent.modules.SanaaPhotoEvidence
import co.sanaa.agent.modules.StudioCatalogue

/** Derived from the selected artwork. Studio can replace the candidate's short
 * gallery with the full ordered gallery after the first photo check. */
internal class CataloguePhotoPlan(primary: String, ad: AmaraAdSpec) {
    val full = ProductAdTemplate.fullGallery(ad)
    val exactPrimary = ad.studio?.has(co.sanaa.agent.modules.BuyerStory.KEY) == true || ProductPhotoCrops.needsExactOrder(ad) || SanaaPhotoEvidence.reviewedPrimary(ad)
    val fixed = full || ProductPhotoCrops.needsExactOrder(ad) ||
        AdTemplateRegistry.isSanaa(ad.template) ||
        (ad.studio?.optBoolean(AdStudioPolicy.PORTRAIT_ART) == true && exactPrimary)
    val required = if (fixed) TikTokPhotoSelection.requiredSlots(primary, ad.gallery, full) else emptyList()
    val urls = if (fixed) required else (listOf(primary) + ad.gallery).filter(String::isNotBlank).distinct()
    val aligned = primary.isNotBlank() && (!exactPrimary || primary == ad.gallery.firstOrNull()) &&
        (!full || required.firstOrNull() == primary && required.size in 1..StudioCatalogue.MAX_SHOTS &&
            required.distinct() == required && required.none(String::isBlank))
    // The preference store normalizes text. Hash the exact ordered URL bytes first.
    val fingerprint = BoundTikTokMedia.sha256(listOf("layout-v3", fixed.toString(), full.toString(),
        primary, urls.joinToString("\u0000"), ad.stampWording, ad.template, ad.format,
        ad.motion?.version.orEmpty(), ad.catalogueTitle, ad.brand).joinToString("\u0000").toByteArray())

    fun missing(remembered: (String) -> Boolean?) =
        required.firstOrNull { remembered(TikTokPhotoSelection.missingKey(it)) == false }
}

/** Lives only during one work item's reversible preparation. Never supplies
 * publication bytes. The renderer must still check its own source digests. */
class CataloguePhotoChecks {
    private val checked = mutableSetOf<String>()
    internal fun probe(url: String, requireFresh: Boolean, read: () -> Unit) {
        if (!requireFresh && url in checked) return
        read()
        checked.add(url)
    }
}

internal class CataloguePhotoHttpError(val code: Int) :
    IllegalStateException("Catalogue image download HTTP $code")
