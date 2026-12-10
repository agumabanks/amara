package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Choose from evidence and destination, before binding the immutable creative. */
object AmaraVisualTreatment {
    data class Choice(val direction: String, val reason: String)
    fun choose(ad: AmaraAdSpec, listing: SokoListing): Choice {
        // A service cover may be a supplier/client logo. It is not proof of delivered work.
        if(ad.offeringType=="SERVICE") return Choice("kinetic","Service cover is not verified deliverable photography")
        if(ad.gallery.isEmpty()) return Choice("kinetic","No catalogue photograph is available")
        val digital=Regex("(?i)\\b(sms|software|subscription|download|licen[cs]e)\\b").containsMatchIn(listing.title)
        if(digital) return Choice("kinetic","An intangible offer is clearer through words and verified details")
        if(ad.gallery.size>1) return Choice("editorial-cuts","Multiple catalogue photographs show the physical offering")
        if(ad.stampWording.isNotBlank()) return Choice("detail-focus","The actual stamp image and fixed wording identify the offering")
        return Choice("photo-reveal","A real catalogue photograph shows the physical offering")
    }
}
