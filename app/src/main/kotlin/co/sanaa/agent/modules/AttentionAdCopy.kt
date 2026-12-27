package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing

/** Lead with a recognisable desire, then let the verified offer supply the facts. */
object AttentionAdCopy {
    private val genericHooks = listOf("What will you make yours?", "A new idea starts with a closer look.")
    internal fun isGenericHook(value: String): Boolean = value in genericHooks

    private fun words(value:String)=value.lowercase(java.util.Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]+")," ").trim().split(Regex("\\s+")).toSet()
    fun hook(listing:SokoListing,variant:Int=0):String=hook(listing.title,variant)
    fun hook(title:String,variant:Int=0):String {
        val text=title.lowercase(java.util.Locale.ROOT);val tokens=words(title)
        fun has(vararg values:String)=values.any { it in tokens }
        val fixed=StampPhotoWording.expected(title)
        val hooks=when {
            fixed!=null -> listOf("Mark it $fixed.","$fixed. On the record.")
            has("refill","ink","pad") && has("stamp","stamps","stamping") || "ink pad" in text ->
                listOf("Faint impressions? Start with the ink.","Bring your stamp back to life.")
            has("seal","embossing","embosser") ->
                listOf("Make your mark.","Give your documents a finishing touch.")
            has("stamp","stamps") ->
                listOf("Put your name on the work.","Your business. Your mark.")
            "business card" in text ->
                listOf("Be remembered after the handshake.","Turn an introduction into a connection.")
            has("backdrop","exhibition","booth") ->
                listOf("Give your booth a focal point.","Let your booth start the conversation.")
            OfferingVisualEvidence.isGarment(title) ->
                listOf("Make your team recognisable.","Your team. Your identity.")
            "brand identity" in text || "brand style" in text ->
                listOf("Give your business an identity of its own.","Make your identity one people remember.")
            has("flyer","leaflet","banner","poster","sign","signs") ->
                listOf("Give them a reason to stop and look.","Your next offer deserves to be seen.")
            has("logo","branding") ->
                listOf("Build a brand you are proud to show.","What should people remember about you?")
            has("training","course","workshop") ->
                listOf("Ready for your next step?", "Turn curiosity into a new skill.")
            has("website") || "web design" in text ->
                listOf("Your next customer is looking.","Give your business a place to be found.")
            "annual report" in text || "report design" in text ->
                listOf("Your year's work deserves a story.","Let people see the work behind the numbers.")
            has("thermal") && has("printer") ->
                listOf("What would you print on the go?", "What needs printing today?")
            "delivery note" in text ->
                listOf("Record each handover.", "Keep track of goods delivered.")
            has("receipt","receipts","invoice","invoices") ->
                listOf("Every sale deserves a clear record.","Keep the story of each sale clear.")
            has("gift","gifts") ->
                listOf("Make someone feel remembered.","A thoughtful gesture starts here.")
            has("shirt","shirts","uniform","uniforms","branded","embroidered") ->
                listOf("Wear your team's identity with pride.","One team. A look of your own.")
            has("chair","chairs") ->
                listOf("Make room for a better workday.","Your workday starts with your space.")
            has("shoe","shoes","sneaker","sneakers","sandals","boot","boots","slide","slides","clog","clogs","mule") ->
                when {
                    has("school") -> listOf("Ready for the school run?", "Start the school day with the right pair.")
                    has("running","sports","hiking","climbing") -> listOf("Which pair is coming on your next outing?", "Find your next pair for the days ahead.")
                    has("formal","dress","office") -> listOf("Your next occasion starts with the shoes.", "Give your next outfit a finishing touch.")
                    has("sandals","slide","slides","clogs","mule") -> listOf("Meet your next everyday pair.", "Your next easygoing look starts here.")
                    else -> listOf("Meet your next pair.", "Which pair fits your next outfit?")
                }
            else -> genericHooks
        }
        return hooks[Math.floorMod(variant,hooks.size)]
    }
    fun question(listing:SokoListing):String {
        val t=listing.title.lowercase(java.util.Locale.ROOT)
        return when {
            StampPhotoWording.expected(listing.title)!=null -> "Message us to confirm ink and availability."
            Regex("\\b(stamp|stamps|stamping)\\b").containsMatchIn(t) && Regex("\\b(ink|refill|pad)\\b").containsMatchIn(t) -> "Which stamp model and ink colour are you using?"
            Regex("\\b(stamp|seal|embosser|embossing)\\b").containsMatchIn(t) -> "What wording or design do you have in mind?"
            "business card" in t -> "Send the name and contact details you want on yours."
            Regex("\\b(flyer|leaflet|banner|poster|logo|branding)\\b").containsMatchIn(t) -> "Tell us what you want people to notice."
            Regex("\\b(training|course|workshop)\\b").containsMatchIn(t) -> "What would you like to learn? Ask us about the scope."
            listing.raw.optString("offering_type")=="SERVICE" -> "Send your brief and deadline so we can confirm the scope."
            Regex("\\b(shoe|shoes|sneaker|sneakers|sandals|boots|boot|slides?|clogs?|mules?)\\b").containsMatchIn(t) -> when {
                Regex("\\b(school)\\b").containsMatchIn(t) -> "Which size should we reserve for the school run?"
                Regex("\\b(running|sports|hiking|climbing)\\b").containsMatchIn(t) -> "Which size and activity should we match for you?"
                else -> "Which size and colour would feel right for you? Message us to check availability."
            }
            else -> "Which details matter to you? Message us to confirm availability."
        }
    }
}
