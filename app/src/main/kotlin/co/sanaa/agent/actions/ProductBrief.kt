package co.sanaa.agent.actions

import android.graphics.Typeface
import co.sanaa.agent.modules.AmaraAdSpec

internal class ProductBrief(ad: AmaraAdSpec) {
    val title = ad.catalogueTitle.ifBlank { ad.headline }.let {
        if (ad.youtubeSafeCta) co.sanaa.agent.core.shorts.YouTubeLinkPolicy.cleanTitle(it) else it
    }
    val theme = "automatic"
    val price = true
    val phone = true
    val link = true
    val details = true
    val hooks = true
    val shorts = ad.youtubeSafeCta
    val fact = ""
    fun font(weight: String, condensed: Boolean=false): Typeface =
        SanaaFonts.productFace(weight,condensed)
}
