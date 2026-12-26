package co.sanaa.agent.modules

/** Crops from the reviewed catalogue originals, keyed by their verified image hashes. */
internal object ProductPhotoCrops {
    data class Crop(val left: Int, val top: Int, val right: Int, val bottom: Int, val sourceHeight: Int)

    private val crops = mapOf(
        SanaaPhotoEvidence.DOCTOR_FRONT to Crop(72, 76, 592, 353, 480),
        SanaaPhotoEvidence.DOCTOR_CONTEXT to Crop(60, 45, 625, 450, 480),
        SanaaPhotoEvidence.GOGGLES_FRONT to Crop(190, 25, 545, 205, 480),
        "b909a467bc103556c1f97d5f18077f85aae637f452662e2eea9eef8badf2acb1" to Crop(80, 174, 716, 905, 960),
        "633b82a35fc1a0409e1d6156a3885067292b6d7003de20ae9a3ea510f96e2393" to Crop(7, 66, 713, 928, 960),
        "54de8eefee1f0da8eacdcc841b2e6222b77ea6614d09a1856101372bc983f816" to Crop(31, 34, 685, 919, 960),
    )

    fun hash(url: String): String? = url.substringBefore('?').substringAfterLast('-').removeSuffix(".jpg").takeIf { it in crops || it in setOf(SanaaPhotoEvidence.GYM_ANGLE,SanaaPhotoEvidence.GYM_FRONT,SanaaPhotoEvidence.GYM_THIRD) }
    fun forUrl(url: String): Crop? = hash(url)?.let(crops::get)
    fun needsExactOrder(ad: AmaraAdSpec): Boolean = ProductAdTemplate.forArtwork(ad) != null && ad.gallery.take(3).any { hash(it) != null }
}
