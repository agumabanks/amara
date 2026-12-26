package co.sanaa.agent.modules

/** Opt-in artwork families for the product-focused designs in Ad Studio. */
internal enum class ProductAdTemplate(val id: String, val label: String, val description: String) {
    BRIGHT("bright-catalogue", "Bright Catalogue", "Daylight, editorial type and a soft studio sweep."),
    FROSTED("frosted-gallery", "Frosted Gallery", "Pearl glass and gently changing catalogue views."),
    SPORT("sport-poster", "Sport Poster", "Oversized condensed type and fast diagonal light trails."),
    MIDNIGHT("midnight-glass", "Midnight Glass", "Black glass, a moving spotlight and a reflected product."),
    PRISM("prism-glass", "Prism Glass", "Iridescent lenses drift through peach and violet light."),
    ORBIT("orbit-glass", "Orbit Glass", "A rotating halo and particles in deep blue light."),
    DEPTH("depth-3d", "Depth 3D", "A sculpted stage with a moving camera and layered arches."),
    KINETIC("kinetic-focus", "Kinetic Focus", "Rhythmic type reveals and punchy changes of scale.");

    companion object {
        const val REVISION = "product-motion-v7"
        const val ART_KEY = "product_motion_revision"
        fun fromId(id: String): ProductAdTemplate? = entries.firstOrNull { it.id == id }
        fun current(ad: AmaraAdSpec): ProductAdTemplate? = fromId(ad.template) ?:
            ad.motion?.takeIf { it.version == AmaraMotionPlan.CONVERSION_VERSION }?.let {
                if (it.design == "liquid-glass") PRISM else fromId(it.design)
            }

        fun pick(row: co.sanaa.agent.api.SokoListing, channel: String, variant: Int): String {
            val ranked = ProductDirection.ranked(row, channel, entries.map { it.id })
            return ranked[Math.floorMod(variant, ranked.size)]
        }
    }
}
