package co.sanaa.agent.modules

/** Curated detail coordinates belong to an exact, inspected photograph, never a product keyword alone.
 * Downloaders verify these original bytes before normalization. Unrecognised items get a whole-photo composition. */
object SanaaPhotoEvidence {
    const val DOCTOR_FRONT = "d1da791b483191aed1aad07fd7584e296738a6ef4ef2468ee76bba57862f283d"
    const val DOCTOR_CONTEXT = "149432654fd87284821fc91e8d1be17a3a0580872cfa58f0861080b242abc775"
    const val GOGGLES_FRONT = "608ed76e3f646af0e6ebd82cd4f6df51873a702b5ad41eb86757b314ac3d35fd"
    private fun doctorTitle(ad: AmaraAdSpec) = ad.offeringType == "PRODUCT" &&
        Regex("(?i)doctor").containsMatchIn(ad.catalogueTitle) && Regex("(?i)kit").containsMatchIn(ad.catalogueTitle)
    fun sourceHash(ad: AmaraAdSpec, url: String): String? {
        if (!AdTemplateRegistry.isSanaa(ad.template)) return null
        val sources=when {
            doctorTitle(ad) -> listOf(DOCTOR_FRONT,DOCTOR_CONTEXT)
            ad.offeringType=="PRODUCT" && ad.catalogueTitle.contains("goggles",true) -> listOf(GOGGLES_FRONT)
            else -> emptyList()
        }
        return sources.firstOrNull { url.substringBefore('?').endsWith("-$it.jpg") }
    }
    fun doctorFront(ad: AmaraAdSpec) = sourceHash(ad, ad.gallery.firstOrNull().orEmpty()) == DOCTOR_FRONT
    fun doctorContext(ad: AmaraAdSpec) = sourceHash(ad, ad.gallery.getOrNull(1).orEmpty()) == DOCTOR_CONTEXT
    fun gogglesFront(ad:AmaraAdSpec) = sourceHash(ad,ad.gallery.firstOrNull().orEmpty())==GOGGLES_FRONT
    fun reviewedPrimary(ad:AmaraAdSpec) = doctorFront(ad) || gogglesFront(ad)
    fun campaignHeadline(ad: AmaraAdSpec): String {
        val title = ad.catalogueTitle.ifBlank { ad.headline }.replace(Regex("\\s+"), " ").trim()
        if (doctorFront(ad)) return when (ad.template) {
            "sanaa-discovery" -> "THE DOCTOR IS IN."
            "sanaa-annotation" -> "Listen up,\nlittle doctor."
            else -> "House calls.\nSmall scale."
        }
        // Catalogue identity survives long names and the older short-headline fallback.
        return ad.studio?.optString("sanaa_catalogue_headline")?.takeIf(String::isNotBlank) ?: title
    }
}
