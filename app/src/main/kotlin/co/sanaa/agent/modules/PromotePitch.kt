package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** A catalogue-based suggestion for WhatsApp. It carries no inferred sales or stock claims. */
internal class PromotePitch private constructor(
    val story: BuyerStory,
    private val idea: String,
    private val reason: String,
    private val check: String,
    private val angles: List<AudienceAdCopy.Angle>,
) {
    fun angle(visit: Int) = angles[Math.floorMod(visit, angles.size)]

    fun preview() = mapOf(
        "idea" to idea, "reason" to reason, "check" to check,
        "angles" to angles.map { mapOf("opening" to it.opening, "reply" to it.question) },
    )

    companion object {
        fun from(listing: SokoListing): PromotePitch? {
            val title = listing.title.replace(Regex("\\s+"), " ").trim()
            val story = BuyerStory.identify(title, listing.raw.optString("offering_type") == "SERVICE") ?: return null
            val first = AudienceAdCopy.Angle(story.beats.first(), story.responsePrompt(title))
            return when (story) {
                BuyerStory.FOOTWEAR -> PromotePitch(story,
                    "Check the fit before the trip",
                    "A shopper can ask about a pair in one short reply before travelling to the shop.",
                    "Wait if you can’t check sizes and colours for this pair.",
                    listOf(first,
                        AudienceAdCopy.Angle(story.beats[1], "Tell us your size and preferred colour so we can check."),
                        AudienceAdCopy.Angle(story.opening("editorial"), "Message us with the shoe name and size to check availability.")))
                BuyerStory.RECEIPTS -> PromotePitch(story,
                    "Catch the next receipt book order",
                    "Quantity and deadline give the printer a starting point for a quote.",
                    "Confirm the page count and print schedule before promising a date.",
                    listOf(first,
                        AudienceAdCopy.Angle(story.beats[1], "Send the receipt size and the name you want printed."),
                        AudienceAdCopy.Angle(story.opening("typography"), "Tell us how many books you need and by what date.")))
                BuyerStory.PHONE -> PromotePitch(story,
                    "Let buyers inspect the actual phone",
                    "A catalogue photo can’t show the condition of a particular handset.",
                    "Wait until you can verify the exact unit, battery and storage.",
                    listOf(first,
                        AudienceAdCopy.Angle(story.opening("editorial"), "Tell us how much storage you need so we can check this unit."),
                        AudienceAdCopy.Angle(story.opening("gallery"), "Ask for photos and battery details before you decide.")))
            }
        }
    }
}
