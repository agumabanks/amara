package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Catalogue examples identify tangible custom goods; covers cannot prove client deliverables.
 * Kept separate from v5/v6 selection so saved creatives retain their original identity. */
object OfferingVisualEvidence {
    private val abstract = Regex("(?i)\\b(design|consultation|consulting|training|software|subscription|download|licen[cs]e|sms)\\b")
    private val garment = Regex("(?i)^(?:(?:branded|custom|embroidered|printed|personalised|personalized)\\s+){0,2}(?:chef coats?|t[ -]shirts?|polo shirts?|uniforms?|aprons?|overalls?|caps?)\\b")
    private val tangible = Regex("(?i)^(?:(?:branded|custom|embroidered|printed|personalised|personalized)\\s+){0,2}(?:chef coats?|t[ -]shirts?|polo shirts?|uniforms?|aprons?|overalls?|caps?|business cards?|brochures?|flyers?|banners?|backdrops?|receipt books?|calendars?|mugs?)\\b")
    // v8 additionally recognises explicit catalogue garment modifiers. v7 is immutable.
    private val garmentV8=Regex(garment.pattern.replace("personalized)","personalized|basic|waist|bib)").replace("{0,2}","{0,4}"))
    private val tangibleV8=Regex(tangible.pattern.replace("personalized)","personalized|basic|waist|bib)").replace("{0,2}","{0,4}"))
    private fun garments(version:String)=if(version in setOf(AmaraMotionPlan.VERSION,AmaraMotionPlan.CONVERSION_VERSION,AmaraMotionPlan.REFERENCE_VERSION,AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION))garmentV8 else garment
    private fun goods(version:String)=if(version in setOf(AmaraMotionPlan.VERSION,AmaraMotionPlan.CONVERSION_VERSION,AmaraMotionPlan.REFERENCE_VERSION,AmaraMotionPlan.PREVIOUS_CONVERSION_VERSION))tangibleV8 else tangible
    fun isGarment(title:String,version:String=AmaraMotionPlan.VERSION)=!abstract.containsMatchIn(title) && garments(version).containsMatchIn(title.trim())
    fun choose(ad:AmaraAdSpec,listing:SokoListing,version:String=AmaraMotionPlan.VERSION):AmaraVisualTreatment.Choice {
        if(ad.offeringType!="SERVICE")return AmaraVisualTreatment.choose(ad,listing)
        if(CatalogueVisualReview.conflict(listing.title,ad.gallery))
            return AmaraVisualTreatment.Choice("kinetic","Reviewed catalogue photograph conflicts with the advertised variant")
        if(ad.gallery.isEmpty() || abstract.containsMatchIn(listing.title) || !goods(version).containsMatchIn(listing.title.trim()))
            return AmaraVisualTreatment.Choice("kinetic","The service cover is not evidence of a tangible catalogue offering")
        return AmaraVisualTreatment.Choice(if(ad.gallery.size>1)"editorial-cuts" else "photo-reveal",
            "Real catalogue examples identify these custom goods, without claiming completed client work")
    }
    /** A verbatim, complete offering name; full variants and facts remain in the caption. */
    fun displayTitle(title:String,version:String=AmaraMotionPlan.VERSION):String = if(abstract.containsMatchIn(title))title else
        goods(version).find(title.trim())?.value?.takeIf{it.length<=55} ?: title
}
