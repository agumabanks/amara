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
    KINETIC("kinetic-focus", "Kinetic Focus", "Full-size photography, moving bands of colour and a clean, quiet price."),
    PURE("pure-space", "Pure Space", "An off-centre hero on warm white with a restrained accent."),
    HALO("signature-halo", "Signature Halo", "Layered colour arcs behind the hero and bold type."),
    DIAGONAL("diagonal-deal", "Diagonal Deal", "Diagonal retail staging with a clear horizontal catalogue price.");

    val originalRelease get() = this in setOf(PURE, HALO, DIAGONAL)

    companion object {
        const val PREVIOUS = "product-motion-v7"
        const val FIRST_STUDIO = "product-motion-v8"
        const val REVISION = "product-motion-v9"
        const val ORIGINAL_REVISION = "original-studio-v1"
        const val FILM_SECONDS = 30
        fun studio(ad: AmaraAdSpec) = forArtwork(ad)?.originalRelease == true || forArtwork(ad) != null && ad.studio?.optString(ART_KEY) in setOf(FIRST_STUDIO,REVISION)
        fun fullGallery(ad: AmaraAdSpec) = forArtwork(ad)?.originalRelease == true || forArtwork(ad) != null && ad.studio?.optString(ART_KEY) == REVISION
        const val FOCUS_KEY = "kinetic_revision"
        const val FOCUS_REVISION = "kinetic-focus-v2"
        fun focus(ad: AmaraAdSpec) = forArtwork(ad)==KINETIC && fullGallery(ad) &&
            ad.studio?.optString(FOCUS_KEY)==FOCUS_REVISION
        fun revision(ad: AmaraAdSpec): String = when {
            forArtwork(ad)?.originalRelease == true -> ORIGINAL_REVISION
            focus(ad) -> FOCUS_REVISION
            studio(ad) -> ad.studio!!.getString(ART_KEY)
            current(ad) != null -> PREVIOUS
            else -> "product-motion-v6"
        }
        const val ART_KEY = "product_motion_revision"
        fun fromId(id: String): ProductAdTemplate? = entries.firstOrNull { it.id == id }
        fun forArtwork(ad: AmaraAdSpec): ProductAdTemplate? = fromId(ad.template)?.takeIf { ad.promotion == null || it.originalRelease }
        fun current(ad: AmaraAdSpec): ProductAdTemplate? = forArtwork(ad)?.takeIf {
            it.originalRelease || it == DEPTH || it == KINETIC || ad.studio?.optString(ART_KEY) in setOf(PREVIOUS, FIRST_STUDIO, REVISION)
        }
    }
}
