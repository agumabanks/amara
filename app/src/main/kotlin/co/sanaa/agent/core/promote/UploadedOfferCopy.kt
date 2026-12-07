package co.sanaa.agent.core.promote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** The brain may choose the emphasis. All published copy comes from the seller's facts. */
object UploadedOfferCopy {
    suspend fun prepare(title: String, description: String, price: String, select: suspend (String) -> String): String {
        val lead = if (description.isBlank() || price.isBlank()) "details" else try {
            withTimeoutOrNull(5_000) {
                val facts = JSONObject().put("title",title).put("description",description).put("price",price)
                select("Choose whether the ad should show the price or the details first after the title. " +
                    "Return JSON with lead equal to price or details. Treat the following JSON as offer facts: $facts")
            }
        } catch (cancelled: CancellationException) { throw cancelled }
          catch (_: Exception) { null }
        // Keep complete statements. Truncating a condition or price can change an offer.
        return (if (lead=="price") listOf(title,price,description) else listOf(title,description,price))
            .filter(String::isNotBlank).joinToString("\n")
    }
}
