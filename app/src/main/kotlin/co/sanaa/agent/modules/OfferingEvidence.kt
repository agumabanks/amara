package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** A catalogue paragraph can contain generic sales boilerplate. Public evidence
 * must describe a concrete attribute; an unattributed problem claim is not one. */
internal object OfferingEvidence {
    private val customGoods = Regex("(?i)\\b(?:pens?|pencils?|notebooks?|business cards?|brochures?|flyers?|banners?|backdrops?|receipt books?|calendars?|mugs?|cups?|stamps?|chef coats?|t[ -]shirts?|polo shirts?|uniforms?|aprons?|overalls?|caps?|flasks?|clocks?|gift sets?|badges?|name tags?|signs?)\\b")
    // Custom physical goods may be catalogued as services; their photos still identify the offering.
    fun abstractService(ad: AmaraAdSpec) = ad.offeringType == "SERVICE" &&
        !customGoods.containsMatchIn(ad.catalogueTitle.ifBlank { ad.headline })
    private val claims = Regex("(?i)guarantee|\\bbest\\b|number one|#1|trusted by|everyone|perfect|limited.time|hurry|only today|picture this|premium|elevate|unlock|game.changer|transform|skyrocket|\\b(?:cheap|weak|bad|poor|waste|forgotten|boost|unforgettable)\\b|thrown away|cost businesses|increase (?:sales|trust)|long after")
    private val attribute = Regex("(?i)\\b(?:blue|red|green|black|white|cotton|fabric|adjustable|wood|bamboo|oak|steel|aluminium|plastic|leather|ink|pre.inked|self.inking|double.sided|single.sided|dimensions|vector|svg|eps|pdf|png|jpg|jpeg|a[0-6])\\b|\\b[0-9]+(?:\\.[0-9]+)?\\s*(?:gsm|cm|mm|metres?|meters?|inches?|pages?|pieces?|sheets?|revisions?)\\b")
    fun fact(listing: SokoListing, limit: Int = 90): String =
        AudienceAdCopy.catalogueBody(listing.description).split(Regex("(?<=[.!?])\\s+"))
            .map { sentence ->
                if (sentence.startsWith(listing.title, true)) {
                    val rest = sentence.drop(listing.title.length)
                    if (rest.isEmpty() || rest.first().isWhitespace() || rest.first() in "-—:.")
                        rest.trimStart(' ', '-', '—', ':', '.') else sentence
                } else sentence
            }.firstOrNull { sentence ->
                sentence.length in 1..limit && sentence.split(Regex("\\s+")).size <= 20 &&
                    !sentence.endsWith('?') && !sentence.endsWith('…') &&
                    !Regex("(?i)^(?:is|are|was|were|has|have|can|will|would|should|helps?|keeps?)\\b").containsMatchIn(sentence) &&
                    !claims.containsMatchIn(sentence) && attribute.containsMatchIn(sentence)
            }.orEmpty()
}
