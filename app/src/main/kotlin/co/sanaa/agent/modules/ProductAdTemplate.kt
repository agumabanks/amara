package co.sanaa.agent.modules

/** Opt-in artwork families for the product-focused designs in Ad Studio. */
internal enum class ProductAdTemplate(val id: String, val label: String, val description: String) {
    BRIGHT("bright-catalogue", "Bright Catalogue", "Daylight, editorial type and a soft studio sweep."),
    FROSTED("frosted-gallery", "Frosted Gallery", "Pearl glass and gently changing catalogue views."),
    SPORT("sport-poster", "Sport Poster", "Oversized condensed type and fast diagonal light trails."),
    MIDNIGHT("midnight-glass", "Midnight Glass", "Black glass, a moving spotlight and a reflected product."),
    PRISM("prism-glass", "Prism Glass", "Pearl light, a refracted glass edge and editorial type."),
    ORBIT("orbit-glass", "Orbit Glass", "A deep night sky, a moving light trail and a sculpted halo."),
    DEPTH("depth-3d", "Depth 3D", "A sculpted stage with a moving camera and layered arches."),
    KINETIC("kinetic-focus", "Kinetic Focus", "Rhythmic type reveals and punchy changes of scale.");

    companion object {
        const val PREVIOUS = "product-motion-v7"
        const val FIRST_STUDIO = "product-motion-v8"
        const val REVISION = "product-motion-v9"
        const val FILM_SECONDS = 30
        fun studio(ad: AmaraAdSpec) = forArtwork(ad) != null && ad.studio?.optString(ART_KEY) in setOf(FIRST_STUDIO,REVISION)
        fun fullGallery(ad: AmaraAdSpec) = forArtwork(ad) != null && ad.studio?.optString(ART_KEY) == REVISION
        fun revision(ad: AmaraAdSpec): String = when {
            studio(ad) -> ad.studio!!.getString(ART_KEY)
            current(ad) != null -> PREVIOUS
            else -> "product-motion-v6"
        }
        const val ART_KEY = "product_motion_revision"
        fun fromId(id: String): ProductAdTemplate? = entries.firstOrNull { it.id == id }
        fun forArtwork(ad: AmaraAdSpec): ProductAdTemplate? = if (ad.promotion == null) fromId(ad.template) else null
        fun current(ad: AmaraAdSpec): ProductAdTemplate? = forArtwork(ad)?.takeIf {
            it == DEPTH || it == KINETIC || ad.studio?.optString(ART_KEY) in setOf(PREVIOUS, FIRST_STUDIO, REVISION)
        }
    }
}
