package co.sanaa.agent.modules

/** Observed source-data conflict, reviewed 2026-10-04: this image shows a black chef coat.
 * Keep its full-white offer factual and words-only until a matching image is supplied.
 * Exact URL and advertised variant are both required; other garments remain eligible. */
object CatalogueVisualReview {
    private const val BLACK_CHEF_COAT="https://soko24.co/uploads/all/AEDmC3PE1GqEkRRFBvolDwSn4NebTW6wQvY5JlSY.jpg"
    // A verified, unrelated finance wristband was attached to the school set.
    // Exclude just that gallery view. Other uses of the same photograph remain valid.
    internal fun unsuitableView(title:String, url:String):Boolean =
        title.trim().equals("School Branding Pack",true) &&
            url.substringBefore('?')=="https://soko24.co/uploads/all/oeqj2vJYOjSh6nBEF0gPFfYgFG8JeGmAhDYBX4pY.png"

    fun requireCompatible(ad:AmaraAdSpec) {
        require(!conflict(ad.catalogueTitle.ifBlank { ad.headline },ad.gallery) || ad.format=="video" && ad.motion?.direction=="kinetic") {
            "Catalogue photograph shows a black chef coat while this offering specifies white; matching photograph needed before image publication"
        }
    }
    fun conflict(title:String,gallery:List<String>):Boolean =
        Regex("(?i)\\bchef coats?\\b").containsMatchIn(title) &&
        Regex("(?i)\\b(?:full\\s+)?white\\b").containsMatchIn(title) && BLACK_CHEF_COAT in gallery
}
