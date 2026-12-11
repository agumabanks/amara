package co.sanaa.agent.modules

/** Opt-in artwork families for the product-focused designs in Ad Studio. */
internal enum class ProductAdTemplate(val id: String, val label: String, val description: String) {
    BRIGHT("bright-catalogue", "Bright Catalogue", "Blue contrast and a framed photo that snaps into place."),
    FROSTED("frosted-gallery", "Frosted Gallery", "A large photo on soft glass, with real alternate views."),
    SPORT("sport-poster", "Sport Poster", "Lime angles, sweeping lanes and a bold price strip."),
    MIDNIGHT("midnight-glass", "Midnight Glass", "A midnight gradient with a glass rim that travels with the photo.");

    companion object {
        const val REVISION = "product-motion-v1"
        fun fromId(id: String): ProductAdTemplate? = entries.firstOrNull { it.id == id }
        fun forArtwork(ad: AmaraAdSpec): ProductAdTemplate? = if (ad.promotion == null) fromId(ad.template) else null
    }
}
