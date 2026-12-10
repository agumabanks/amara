package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.growth.MarketGrowthReview

/** A recognisable buying situation, then catalogue evidence. No invented customer stories. */
internal object AudienceAdCopy {
    data class Angle(val opening: String, val question: String)
    fun angle(listing: SokoListing, variant: Int = 0): Angle {
        val title=listing.title.lowercase()
        val service=listing.raw.optString("offering_type")=="SERVICE"
        val inkSupply=Regex("\\b(?:stamp(?:ing)? ink|ink pad|ink refill|refill ink)\\b").containsMatchIn(title)
        val choices=when {
            "receipt" in title -> listOf(Angle("Clear receipts for the shop counter.","What business details should appear on yours?"),Angle("Make the details of each sale easy to follow.","Which receipt size does your counter use?"))
            "stamp" in title && !inkSupply -> listOf(Angle("Signing off invoices or office paperwork every day?", "What wording do you need on your stamp?"),Angle("Bring clarity to the day's paperwork.","Which details should your stamp show?"))
            inkSupply -> listOf(Angle("Stamp impressions getting faint? Check the ink and pad before replacing the stamp.","Which stamp model and ink colour are you using?"))
            "business card" in title -> listOf(Angle("Make your next introduction easy to remember.","What name and contact details should your cards carry?"))
            "chair" in title && !service -> listOf(Angle("Choosing a chair for the desk you use every day?", "What desk height and space are you working with?"),Angle("Setting up a work desk? Start with the chair's fit.","Which dimensions do you need us to check?"))
            "sms" in title -> listOf(Angle("Need to update customers who have asked to hear from you?", "Is this for appointment reminders, order updates or an announcement?"))
            "banner" in title || "poster" in title -> listOf(Angle("Your offer needs to be readable before someone walks past.","Where will it be displayed, and what size do you need?"))
            "badge" in title || "id card" in title -> listOf(Angle("Getting staff or guests ready for the day?", "How many people need one, and when are they needed?"))
            "website" in title || "web design" in title -> listOf(Angle("Customers asking where they can see what you offer?", "What should visitors be able to find or do on your site?"))
            "gift set" in title -> listOf(Angle("Choosing a gift for a client or your team?", "How many sets do you need, and who are they for?"))
            service -> listOf(Angle("Have a project in mind? Start with the brief.", "Send your brief and deadline so we can confirm the scope."))
            else -> listOf(Angle("Compare the details before you choose.", "Ask us about the details that matter to you."))
        }
        return choices[Math.floorMod(variant,choices.size)]
    }
    /** FAQ questions and template answers are not evidence about this offering. */
    fun catalogueBody(description:String):String {
        val plain=MarketGrowthReview.plainText(description).replace(Regex("\\s+")," ").trim()
        val faq=Regex("(?i)\\b(?:faqs?|frequently asked questions)\\b").find(plain)
        return (if(faq==null) plain else plain.substring(0,faq.range.first)).trim()
    }
    fun fact(listing: SokoListing, limit: Int = 150): String {
        val plain=catalogueBody(listing.description)
        // Keep a complete factual sentence. Do not turn unverifiable catalogue hype into a trust claim.
        return plain.split(Regex("(?<=[.!?])\\s+"))
             .map { sentence ->
                val rest=sentence.takeIf { it.startsWith(listing.title,ignoreCase=true) }?.drop(listing.title.length)
                if(rest!=null && (rest.isEmpty() || rest.first().isWhitespace() || rest.first() in "-—:."))
                    rest.trimStart(' ', '-', '—', ':', '.') else sentence
            }
            .firstOrNull { sentence ->
            sentence.length in 1..limit && sentence.any(Char::isLetterOrDigit) && !sentence.endsWith("…") && !sentence.endsWith("?") &&
                !Regex("(?i)^(?:is|are|was|were|has|have|had|can|could|will|would|should|may|might|must|helps?|keeps?|combines?|includes?|features?|offers?|provides?)\\b").containsMatchIn(sentence) &&
                !Regex("(?i)guarantee|best|number one|#1|trusted by|everyone|perfect|life.changing|limited.time|hurry|only today|picture this|premium quality|elevate|unlock|game.changer|transform your").containsMatchIn(sentence)
        }.orEmpty()
    }
}
