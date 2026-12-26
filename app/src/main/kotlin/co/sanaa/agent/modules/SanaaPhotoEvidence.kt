package co.sanaa.agent.modules

/** Curated detail coordinates belong to an exact, inspected photograph, never a product keyword alone.
 * Downloaders verify these original bytes before normalization. Unrecognised items get a whole-photo composition. */
object SanaaPhotoEvidence {
    const val DOCTOR_FRONT = "d1da791b483191aed1aad07fd7584e296738a6ef4ef2468ee76bba57862f283d"
    const val DOCTOR_CONTEXT = "149432654fd87284821fc91e8d1be17a3a0580872cfa58f0861080b242abc775"
    const val GOGGLES_FRONT = "608ed76e3f646af0e6ebd82cd4f6df51873a702b5ad41eb86757b314ac3d35fd"
    const val GYM_ANGLE = "99ba11af3d163f5cb5dfc2628294912d0d5a740ce6f8473af21af7815b777a54"
    const val GYM_FRONT = "3e3f0b456b9397100404e3138ad7857aa94400fc09f97f727439c537e90ba520"
    const val GYM_THIRD = "88ad5df5fdd8fd7d21a766195dede5e9c1806623fb2d7c36f00871b9bda83f59"
    private fun doctorTitle(ad: AmaraAdSpec) = ad.offeringType == "PRODUCT" &&
        Regex("(?i)doctor").containsMatchIn(ad.catalogueTitle) && Regex("(?i)kit").containsMatchIn(ad.catalogueTitle)
    // Reviewed side, three-quarter and outsole images. Asset names select the checks,
    // the original download hashes must match before the alternate views can be used.
    private val artemis = linkedMapOf(
        "VsOX0u1ug0DRLMnJB0YuUheHZ441b0LUcvmlzjPb.jpg" to "81f793e9e90e7ab3fe8da68ba907139a04172228613f642ddbde8a57d191d516",
        "3R9r3kSkm9kBEayXTx0jAo6PEF90dXwii0gs2hCS.jpg" to "e72be26dbfce2d779aeaba1f045c06bedaf92b7f9c9e24260c4dacde7be586ae",
        "baF6zvHQyiFucuapExfUrEO8tDHRioABb0YmCEGg.jpg" to "045a3a03b151a53f2be31f255ec9962032544e54c9a9035e97c66ab270b0874b"
    )
    private fun asset(url: String) = url.substringBefore('?').substringAfterLast('/')
    internal fun shoeAngles(ad: AmaraAdSpec): List<String> {
        val primary = ad.gallery.take(1)
        if (!ad.catalogueTitle.equals("Campus Men's Artemis Running Shoes", true) ||
            primary.isEmpty() || asset(primary.first()) != artemis.keys.first()) return primary
        return artemis.keys.map { name -> ad.gallery.singleOrNull { asset(it) == name } ?: return primary }
    }
    fun sourceHash(ad: AmaraAdSpec, url: String): String? {
        if (BuyerStory.bound(ad) == BuyerStory.FOOTWEAR && ad.gallery.size == 3)
            return requireNotNull(artemis[asset(url)])
        if (ProductAdTemplate.forArtwork(ad) != null) return ProductPhotoCrops.hash(url)
        if (!AdTemplateRegistry.isSanaa(ad.template) && ad.studio?.optBoolean(AdStudioPolicy.PORTRAIT_ART) != true) return null
        val sources=when {
            doctorTitle(ad) -> listOf(DOCTOR_FRONT,DOCTOR_CONTEXT)
            ad.offeringType=="PRODUCT" && ad.catalogueTitle.contains("goggles",true) -> listOf(GOGGLES_FRONT)
            ad.offeringType=="PRODUCT" && Regex("(?i)\\bgr[ae]y\\b").containsMatchIn(ad.catalogueTitle) &&
                ad.catalogueTitle.contains("gym",true) && ad.catalogueTitle.contains("bag",true) -> listOf(GYM_ANGLE,GYM_FRONT,GYM_THIRD)
            else -> emptyList()
        }
        return sources.firstOrNull { url.substringBefore('?').endsWith("-$it.jpg") }
    }
    fun doctorFront(ad: AmaraAdSpec) = sourceHash(ad, ad.gallery.firstOrNull().orEmpty()) == DOCTOR_FRONT
    fun doctorContext(ad: AmaraAdSpec) = sourceHash(ad, ad.gallery.getOrNull(1).orEmpty()) == DOCTOR_CONTEXT
    fun gogglesFront(ad:AmaraAdSpec) = sourceHash(ad,ad.gallery.firstOrNull().orEmpty())==GOGGLES_FRONT
    fun gymViews(ad:AmaraAdSpec) = sourceHash(ad,ad.gallery.firstOrNull().orEmpty())==GYM_ANGLE &&
        sourceHash(ad,ad.gallery.getOrNull(1).orEmpty())==GYM_FRONT
    fun reviewedPrimary(ad:AmaraAdSpec) = doctorFront(ad) || gogglesFront(ad) || gymViews(ad)
    fun campaignHeadline(ad: AmaraAdSpec): String {
        val title = ad.catalogueTitle.ifBlank { ad.headline }.replace(Regex("\\s+"), " ").trim()
        if (!AdStudioPolicy.visible(ad,"showHook")) return title
        if (doctorFront(ad)) return when (ad.template) {
            "sanaa-discovery" -> "THE DOCTOR IS IN."
            "sanaa-annotation" -> "Listen up,\nlittle doctor."
            else -> "House calls.\nSmall scale."
        }
        // Catalogue identity survives long names and the older short-headline fallback.
        return ad.studio?.optString("sanaa_catalogue_headline")?.takeIf(String::isNotBlank) ?: title
    }
}
