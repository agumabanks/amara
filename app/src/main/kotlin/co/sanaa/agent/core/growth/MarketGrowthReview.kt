package co.sanaa.agent.core.growth

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ActionRisk
import co.sanaa.agent.core.market.MarketAnalyzer
import org.json.JSONArray
import org.json.JSONObject

/** Makes research reviewable against our own catalogue. Competitor claims never become our stock. */
class MarketGrowthReview(private val memory: AmaraMemory, private val market: MarketAnalyzer, private val store: GrowthStore) {
    fun review(offerings: List<SokoListing>): JSONObject {
        val shopScope = catalogueScope(offerings)
        market.recordReview(offerings)
        val decisions = JSONArray()
        val comparisons = JSONArray()
        var drafts = 0
        val positions = market.positions(offerings)
        for (item in offerings) {
            val issues = co.sanaa.agent.modules.ServiceListingChecklist.missing(item).toMutableList()
            if (item.imageUrl.isNullOrBlank()) issues += "Supply an original photo of this offering"
            if (item.priceUgx <= 0) issues += "Confirm price and unit with the business"
            if (item.stock == 0) issues += "Confirm restock before promoting this product"
            val clean = plainText(item.description)
            if (clean != item.description) issues += "Clean existing description formatting without changing product facts"
            if (clean.length < 80) issues += "Confirm specifications, scope, delivery terms and buyer questions before expanding the description"
            val position = positions.getValue(item.id)
            comparisons.put(JSONObject().put("listingId", item.id).put("title", item.title)
                .put("type", GrowthStore.typeOf(item)).put("ownPriceUgx", item.priceUgx)
                .put("comparableOffers", position.competitorCount).put("marketAverageUgx", position.marketAvgUgx)
                .put("marketMinimumUgx", position.marketMinUgx).put("marketMaximumUgx", position.marketMaxUgx))
            if (position.position != "UNKNOWN") issues += position.recommendation
            if (issues.isEmpty()) continue
            val evidence = JSONObject().put("listingId", item.id).put("ownTitle", item.title)
                .put("ownDescription", item.description.take(1800)).put("ownPriceUgx", item.priceUgx)
                .put("comparableOffers", position.competitorCount).put("marketAverageUgx", position.marketAvgUgx)
            val action = issues.joinToString(". ")
            memory.recordBusinessFinding("Market growth review", item.title, "Listing improvement plan", "medium", 0.7,
                evidence.toString(), action)
            // A deterministic copy draft uses ONLY existing owner-catalogue words.
            // It can be reviewed now; the existing exact-edit workflow controls saving.
            if (clean.length in 35..1500 && clean != item.description && drafts < 5 && GrowthStore.typeOf(item) == "PRODUCT") {
                val fields=co.sanaa.agent.modules.SokoEditProposal.prepare(item,"Product Description",clean)
                if(fields!=null) {
                memory.createApprovalRequest(co.sanaa.agent.core.CapabilityIds.APPLY_SOKO_EDIT, item.title,
                    "Clean existing description formatting. Verify the exact Terminal listing before saving. Market prices are research only.",
                    fields.before, fields.after, ActionRisk.LOW_IMPACT_CHANGE)
                drafts++
                }
            }
            decisions.put(JSONObject().put("listingId", item.id).put("title", item.title).put("action", action)
                .put("comparableOffers", position.competitorCount))
        }
        val usefulComparisons = positions.values.count { it.position != "UNKNOWN" }
        val briefs = JSONArray()
        for (opportunity in market.findOpportunities().take(5)) {
            val next = "Confirm a supplier or service provider, actual available stock/capacity, original photos, specifications, landed cost and selling margin before creating a Soko listing. Test interest through relevant customer enquiries."
            briefs.put(JSONObject().put("category", opportunity.category).put("evidence", opportunity.description).put("action", next))
            memory.recordBusinessFinding("Market growth review", opportunity.category, "Sourcing brief", "low", opportunity.confidence,
                JSONObject().put("observed", opportunity.description).toString(), next)
        }
        val report = JSONObject().put("generatedAt", System.currentTimeMillis()).put("shop_scope",shopScope).put("offeringsReviewed", offerings.size)
            .put("sourcingBriefs", briefs).put("decisions", decisions).put("comparisons", comparisons).put("exactTextDrafts", drafts)
            .put("marketEvidenceState", if(usefulComparisons==0) "FRESH_RESEARCH_NEEDED" else "RECENT_COMPARISONS")
            .put("summary", "Catalogue review: ${offerings.size} offerings; ${decisions.length()} improvement plans; $drafts text drafts. $usefulComparisons offerings have enough recent matching asking-price observations; fresh research is needed for the rest. Sales require confirmed order and payment records.")
            .put("newListingRule", "Prepare sourcing/creation briefs from market evidence; publish only after business ownership, supplier, original media, price, stock or service capacity are verified. Terminal login is required for writes.")
        store.saveReport(report)
        return report
    }
    companion object {
        internal fun catalogueScope(offerings: List<SokoListing>): String {
            val scopes = offerings.map { it.raw.optString("shop_scope").trim() }.toSet()
            require(offerings.isNotEmpty() && scopes.size == 1 && scopes.single().isNotBlank()) {
                "Market review needs one verified shop catalogue; no report or edit draft saved"
            }
            return scopes.single()
        }

        internal fun reportMatchesScope(report: JSONObject, scope: String?, now: Long = System.currentTimeMillis(), maxAgeMillis: Long = 7 * 86_400_000L): Boolean =
            !scope.isNullOrBlank() && report.optString("shop_scope") == scope &&
                report.optLong("generatedAt",0L) > 0 && now - report.optLong("generatedAt") in 0..maxAgeMillis

        /** Keep the decision instructions intact within the WhatsApp report size limit. */
        fun managerMessage(report: JSONObject): String = buildString {
            append("Market review of your products and services\n")
            append("Competitor asking prices observed within 7 days; these are not verified sales.\n")
            val comparisons = report.optJSONArray("comparisons") ?: JSONArray()
            var included = 0
            for (i in 0 until comparisons.length()) {
                val row = comparisons.getJSONObject(i)
                val price = row.optLong("ownPriceUgx")
                val count = row.optInt("comparableOffers")
                val line = "${row.optString("title").take(100)}: ours " +
                    (if (price > 0) "UGX $price" else "price not confirmed") +
                    if (count >= 3 && row.optLong("marketAverageUgx") > 0) "; $count comparable offers, UGX ${row.optLong("marketMinimumUgx")}-${row.optLong("marketMaximumUgx")}, average ${row.optLong("marketAverageUgx")}.\n"
                    else "; only $count comparable offers, insufficient price evidence.\n"
                if (length + line.length > 1150) break
                append(line); included++
            }
            if (included < comparisons.length()) append("${comparisons.length() - included} more offerings in Amara Market.\n")
            append("Keep current prices, or reply with the exact offering and new UGX price to prepare a Soko Terminal edit. Confirm matching specifications, condition, service unit and margin first. Prices stay unchanged until an exact edit is approved and its save verified.")
        }

        fun plainText(value: String): String = value.replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&")
            .replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'")
            .replace("&quot;", "\"").replace("&#34;", "\"")
            .replace(Regex("\\s+"), " ").trim()
    }
}
