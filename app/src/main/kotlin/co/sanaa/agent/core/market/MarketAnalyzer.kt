package co.sanaa.agent.core.market

import android.content.Context

/**
 * MarketAnalyzer — combines Jiji, Jumia, and Soko evidence into decisions.
 * Identifies pricing trends, hot products, and opportunities.
 */
class MarketAnalyzer(
    private val context: Context,
    private val db: MarketDatabase
) {
    /**
     * Match Soko offerings to repeated, recent Jiji/Jumia observations. A single
     * listing is never called a trend. Returned IDs are evidence for relaxing a
     * completed rotation, while the posting selector still enforces a repeat gap.
     */
    fun groundedTrendListingIds(
        offerings: List<co.sanaa.agent.api.SokoListing>,
        since: Long = System.currentTimeMillis() - 7L * 86_400_000L,
    ): Set<String> {
        val observed = recentOffers().filter { it.observedAt >= since }
        return offerings.filter { compare(it.title,it.priceUgx.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),observed).position != "UNKNOWN" }
            .mapTo(mutableSetOf()) { it.id }
    }

    private data class Offer(val key:String,val title:String,val price:Int,val seller:String,val source:String,val observedAt:Long) {
        val parsedTitle = MarketEvidence.Title(title)
        fun evidence() = mapOf<String,Any>("reference" to key,"title" to title,"askingPriceUgx" to price,"seller" to seller,"source" to source,"observedAt" to observedAt)
    }
    private fun recentOffers(now:Long=System.currentTimeMillis()):List<Offer> = db.readableDatabase.rawQuery(
        "SELECT listing_key,title,price_ugx,COALESCE(seller_name,''),source,last_seen FROM jiji_listings WHERE last_seen BETWEEN ? AND ? AND price_ugx>0 AND source IN ('JIJI','JUMIA') ORDER BY last_seen DESC LIMIT 5000",
        arrayOf((now-7*86_400_000L).toString(),now.toString())).use { c -> buildList {
            while(c.moveToNext()) add(Offer(c.getString(0),c.getString(1),c.getInt(2),c.getString(3),c.getString(4),c.getLong(5)))
        } }

    private fun titleTokens(value: String): Set<String> = value.lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 4 && it !in setOf("with", "from", "this", "that", "service", "product") }
        .toSet()

    /** Persist dated observations and catalogue-specific comparisons for later review. */
    fun recordReview(offerings: List<co.sanaa.agent.api.SokoListing>, now: Long = System.currentTimeMillis()) {
        val writable=db.writableDatabase
        val positions = positions(offerings)
        writable.beginTransaction()
        try {
            for(category in getTrackedCategories()) {
                val a=analyzeCategory(category)
                val recent=writable.rawQuery("SELECT 1 FROM market_snapshots WHERE category=? AND snapshot_at>=?",arrayOf(category,(now-3_600_000).toString())).use { it.moveToFirst() }
                if(!recent && a.totalListings>0) writable.execSQL("INSERT INTO market_snapshots(category,snapshot_at,avg_price_ugx,min_price_ugx,max_price_ugx,median_price_ugx,total_listings,hot_products) VALUES(?,?,?,?,?,?,?,?)",
                    arrayOf<Any>(category,now,a.avgPriceUgx,a.minPriceUgx,a.maxPriceUgx,a.medianPriceUgx,a.totalListings,"[]"))
            }
            for(item in offerings) {
                if(item.priceUgx<=0 || item.priceUgx>Int.MAX_VALUE) continue
                val position=positions.getValue(item.id)
                writable.delete("soko_vs_market","soko_product_id=?",arrayOf(item.id))
                writable.execSQL("INSERT INTO soko_vs_market(soko_product_id,soko_title,soko_price_ugx,market_avg_ugx,market_min_ugx,market_max_ugx,price_position,competitors_count,analyzed_at,recommendation) VALUES(?,?,?,?,?,?,?,?,?,?)",
                    arrayOf<Any>(item.id,item.title,item.priceUgx,position.marketAvgUgx,position.marketMinUgx,position.marketMaxUgx,position.position,position.competitorCount,now,position.recommendation))
            }
            writable.delete("market_snapshots","snapshot_at<?",arrayOf((now-90L*86400000).toString()))
            writable.setTransactionSuccessful()
        } finally { writable.endTransaction() }
    }

    /** Structured owner dashboard; unlike the legacy prose report this is actionable UI data. */
    fun dashboard(sokoProducts: List<String> = emptyList()): Map<String, Any> {
        val sources = listOf("JIJI", "JUMIA").map { source ->
            val cursor = db.readableDatabase.rawQuery(
                "SELECT COUNT(*), COALESCE(AVG(CASE WHEN last_seen BETWEEN ? AND ? AND price_ugx>0 THEN price_ugx END),0), COALESCE(MAX(last_seen),0), SUM(CASE WHEN last_seen BETWEEN ? AND ? THEN 1 ELSE 0 END) FROM jiji_listings WHERE source = ?",
                arrayOf((System.currentTimeMillis()-7*86_400_000L).toString(),System.currentTimeMillis().toString(),
                    (System.currentTimeMillis()-7*86_400_000L).toString(),System.currentTimeMillis().toString(),source),
            )
            val row = if (cursor.moveToFirst()) mapOf(
                "source" to source,
                "listings" to cursor.getInt(0),
                "averagePriceUgx" to cursor.getDouble(1).toInt(),
                "lastObservedAt" to cursor.getLong(2),
                "recentListings" to cursor.getInt(3),
                "staleListings" to (cursor.getInt(0)-cursor.getInt(3)),
            ) else mapOf("source" to source, "listings" to 0, "averagePriceUgx" to 0, "lastObservedAt" to 0L)
            cursor.close()
            row
        }
        val categories = getTrackedCategories().map { analysis -> analyzeCategory(analysis) }.map {
            mapOf(
                "category" to it.category,
                "listings" to it.totalListings,
                "averagePriceUgx" to it.avgPriceUgx,
                "medianPriceUgx" to it.medianPriceUgx,
                "minimumPriceUgx" to it.minPriceUgx,
                "maximumPriceUgx" to it.maxPriceUgx,
                "hotProducts" to it.hotProducts,
                "topSellers" to it.topSellers.map { seller -> mapOf(
                    "name" to seller.name, "listings" to seller.listingCount, "averagePriceUgx" to seller.avgPriceUgx,
                ) },
            )
        }
        val recent = mutableListOf<Map<String, Any>>()
        db.readableDatabase.rawQuery(
            "SELECT source, title, price_ugx, category, seller_name, last_seen FROM jiji_listings ORDER BY last_seen DESC LIMIT 12",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) recent += mapOf(
                "source" to cursor.getString(0), "title" to cursor.getString(1),
                "priceUgx" to cursor.getInt(2), "category" to cursor.getString(3).orEmpty(),
                "seller" to cursor.getString(4).orEmpty(), "observedAt" to cursor.getLong(5),
            )
        }
        val parsedProducts = sokoProducts.mapNotNull(::parseSokoProduct).distinct().take(200)
        val observedOffers = recentOffers()
        val comparisons = parsedProducts.map { (title, price) ->
            val position = compare(title, price, observedOffers)
            mapOf(
                "product" to title, "ourPriceUgx" to price, "marketAverageUgx" to position.marketAvgUgx,
                "marketMinimumUgx" to position.marketMinUgx, "competitors" to position.competitorCount,
                "position" to position.position, "recommendation" to position.recommendation,
                "marketMedianUgx" to position.marketMedianUgx, "independentSellers" to position.independentSellers,
                "evidence" to position.evidence,
            )
        }
        return mapOf(
            "generatedAt" to System.currentTimeMillis(),
            "evidenceStatus" to if(sources.sumOf { (it["recentListings"] as? Number)?.toInt() ?: 0 } == 0) "NO_RECENT_EVIDENCE" else "RECENT_SAMPLE",
            "coverage" to mapOf("catalogueOfferings" to sokoProducts.size,"comparedOfferings" to comparisons.size,
                "sufficientComparisons" to comparisons.count { it["position"] != "UNKNOWN" },
                "insufficientComparisons" to comparisons.count { it["position"] == "UNKNOWN" }),
            "researchHistory" to db.researchHistory(),
            "decisionCards" to comparisons.filter { it["position"] != "UNKNOWN" }.sortedBy { if(it["position"] == "ABOVE_MARKET") 0 else 1 }.take(6),
            "ownerSummary" to mapOf("headline" to if(comparisons.none { it["position"] != "UNKNOWN" }) "Fresh research needed for your products" else "Price comparisons ready to review",
                "nextAction" to if(comparisons.none { it["position"] != "UNKNOWN" }) "Choose a product below and collect current offers. Your prices stay unchanged." else "Review matching offers, your costs and margin before deciding on price or promotion.",
                "usefulComparisons" to comparisons.count { it["position"] != "UNKNOWN" },
                "freshOffers" to observedOffers.size),
            "researchNextSteps" to comparisons.filter { it["position"] == "UNKNOWN" }.take(12).map {
                mapOf("offering" to it["product"],"query" to it["product"].toString().take(120),
                    "recentComparableOffers" to it["competitors"],
                    "action" to "Research this exact offering; confirm matching model, condition or service scope and unit. At least three recent comparable asking prices are needed.")
            },
            "sources" to sources,
            "categories" to categories,
            "opportunities" to findOpportunities().take(8).map {
                mapOf("category" to it.category, "type" to it.type, "description" to it.description,
                    "potentialRevenueUgx" to it.potentialRevenueUgx, "confidence" to it.confidence)
            },
            "recentListings" to recent,
            "sokoComparisons" to comparisons,
            "totalListings" to sources.sumOf { (it["listings"] as Number).toInt() },
        )
    }

    internal fun parseSokoProduct(raw: String): Pair<String, Int>? {
        val match = Regex("^(.*?) (?:— UGX ([0-9,]+)|\\(UGX ([0-9,]+)\\))$").find(raw.trim()) ?: return null
        val price = (match.groupValues[2].ifBlank { match.groupValues[3] }).replace(",", "").toIntOrNull()
            ?.takeIf { it > 0 } ?: return null
        return match.groupValues[1].trim().takeIf { it.isNotBlank() }?.let { it to price }
    }

    data class CategoryAnalysis(
        val category: String,
        val totalListings: Int,
        val avgPriceUgx: Int,
        val minPriceUgx: Int,
        val maxPriceUgx: Int,
        val medianPriceUgx: Int,
        val topSellers: List<SellerInfo>,
        val hotProducts: List<String>,
        val priceDistribution: Map<String, Int>  // price range -> count
    )

    data class SellerInfo(
        val name: String,
        val listingCount: Int,
        val avgPriceUgx: Int,
        val rating: Float?
    )

    data class CompetitivePosition(
        val ourProduct: String,
        val ourPriceUgx: Int,
        val marketAvgUgx: Int,
        val marketMinUgx: Int,
        val marketMaxUgx: Int,
        val position: String,  // "BELOW_MARKET", "AT_MARKET", "ABOVE_MARKET"
        val competitorCount: Int,
        val recommendation: String,
        val marketMedianUgx: Int = 0,
        val independentSellers: Int = 0,
        val evidence: List<Map<String,Any>> = emptyList(),
    )

    /**
     * Analyze a category and return insights.
     */
    fun analyzeCategory(category: String): CategoryAnalysis {
        val listings = getListings(category)
        if (listings.isEmpty()) {
            return CategoryAnalysis(category, 0, 0, 0, 0, 0, emptyList(), emptyList(), emptyMap())
        }

        val prices = listings.mapNotNull { it.priceUgx?.takeIf { p -> p > 0 } }.sorted()
        if (prices.isEmpty()) return CategoryAnalysis(category, listings.size, 0, 0, 0, 0, emptyList(), emptyList(), emptyMap())
        val avgPrice = prices.average().toInt()
        val minPrice = prices.first()
        val maxPrice = prices.last()
        val medianPrice = prices[prices.size / 2]

        // Top sellers by listing count
        val sellerGroups = listings.groupBy { it.sellerName }
        val topSellers = sellerGroups.map { (name, sellerListings) ->
            SellerInfo(
                name = name,
                listingCount = sellerListings.size,
                avgPriceUgx = sellerListings.mapNotNull { it.priceUgx }.average().toInt(),
                rating = sellerListings.firstOrNull { it.sellerRating != null }?.sellerRating
            )
        }.sortedByDescending { it.listingCount }.take(5)

        // Price distribution
        val priceDist = mutableMapOf<String, Int>()
        for (price in prices) {
            val range = when {
                price < 50000 -> "0-50k"
                price < 100000 -> "50k-100k"
                price < 250000 -> "100k-250k"
                price < 500000 -> "250k-500k"
                price < 1000000 -> "500k-1M"
                else -> "1M+"
            }
            priceDist[range] = (priceDist[range] ?: 0) + 1
        }

        return CategoryAnalysis(
            category = category,
            totalListings = listings.size,
            avgPriceUgx = avgPrice,
            minPriceUgx = minPrice,
            maxPriceUgx = maxPrice,
            medianPriceUgx = medianPrice,
            topSellers = topSellers,
            hotProducts = findHotProducts(listings),
            priceDistribution = priceDist
        )
    }

    /**
     * Compare our Soko product against market.
     */
    fun positions(offerings: List<co.sanaa.agent.api.SokoListing>): Map<String,CompetitivePosition> {
        val observed = recentOffers()
        return offerings.associate { it.id to compare(it.title,it.priceUgx.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),observed) }
    }

    fun compareOurProduct(productTitle: String, ourPriceUgx: Int): CompetitivePosition = compare(productTitle,ourPriceUgx,recentOffers())

    private fun compare(productTitle:String, ourPriceUgx:Int, offers:List<Offer>):CompetitivePosition {
        val parsed = MarketEvidence.Title(productTitle)
        val matching = offers.filter { MarketEvidence.comparable(parsed,it.parsedTitle) }
            .distinctBy { listOf(it.source.lowercase(),it.seller.trim().lowercase(),it.title.trim().lowercase(),it.price.toString()) }
        val prices = matching.map { it.price }.sorted()
        val sellers = matching.map { it.seller.trim().lowercase() }.filter { it.isNotBlank() && it !in setOf("unknown","n/a") }.distinct().size
        val evidence = matching.take(8).map { it.evidence() }
        if (prices.size < 3 || sellers < 2) return CompetitivePosition(productTitle,ourPriceUgx,0,0,0,"UNKNOWN",prices.size,
            "Need 3 recent matching offers from at least 2 identified sellers. Check model, condition and selling unit; keep the current price until evidence is sufficient.", independentSellers=sellers,evidence=evidence)
        val average = prices.average().toInt()
        val middle = prices.size/2
        val median = if(prices.size%2==0) ((prices[middle-1].toLong()+prices[middle])/2).toInt() else prices[middle]
        val position = when { ourPriceUgx < median*0.85 -> "BELOW_MARKET"; ourPriceUgx > median*1.15 -> "ABOVE_MARKET"; else -> "AT_MARKET" }
        val action = when(position) {
            "ABOVE_MARKET" -> "Your price is above the middle of this asking-price sample. Check whether warranty, quality or delivery explains the difference. Review costs and margin before changing it."
            "BELOW_MARKET" -> "Your price is below the middle of this asking-price sample. Check matching specifications and your margin before considering a change."
            else -> "Your price is near the middle of this asking-price sample. Consider clearer photos, specifications and delivery terms before discounting."
        }
        return CompetitivePosition(productTitle,ourPriceUgx,average,prices.first(),prices.last(),position,prices.size,action,median,sellers,evidence)
    }

    /**
     * Find market opportunities.
     */
    fun findOpportunities(): List<MarketOpportunity> {
        val opportunities = mutableListOf<MarketOpportunity>()
        val categories = getTrackedCategories()

        for (category in categories) {
            val analysis = analyzeCategory(category)

            if (analysis.totalListings > 0) opportunities.add(MarketOpportunity(
                category = category, type = "RESEARCH_FOLLOWUP",
                description = "${analysis.totalListings} observed offers in $category. Compare matching models and conditions; sample size does not establish demand or total competition.",
                potentialRevenueUgx = 0, confidence = 0.4,
            ))
        }

        return opportunities.sortedByDescending { it.confidence }
    }

    /**
     * Generate a market report for the owner.
     */
    fun generateReport(): String {
        val categories = getTrackedCategories()
        if (categories.isEmpty()) return "No market evidence yet. Jiji and Jumia observations will appear after an allowed autonomous cycle."

        val sb = StringBuilder()
        sb.appendLine("📊 Market Intelligence Report")
        sb.appendLine("Generated: ${java.text.SimpleDateFormat("MMM dd, HH:mm").format(java.util.Date())}")
        sb.appendLine()

        for (category in categories.take(5)) {
            val analysis = analyzeCategory(category)
            sb.appendLine("## $category")
            sb.appendLine("- Listings: ${analysis.totalListings}")
            sb.appendLine("- Avg price: ${analysis.avgPriceUgx} UGX")
            sb.appendLine("- Range: ${analysis.minPriceUgx}-${analysis.maxPriceUgx} UGX")
            sb.appendLine("- Top seller: ${analysis.topSellers.firstOrNull()?.name ?: "N/A"} (${analysis.topSellers.firstOrNull()?.listingCount ?: 0} listings)")
            sb.appendLine()
        }

        val opportunities = findOpportunities().take(3)
        if (opportunities.isNotEmpty()) {
            sb.appendLine("## Opportunities")
            for (opp in opportunities) {
                sb.appendLine("- [${opp.type}] ${opp.description}")
            }
        }

        return sb.toString()
    }

    private fun getListings(category: String): List<JijiScraper.ScrapedListing> {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT listing_key, title, price_ugx, description, seller_name, seller_rating, location, category, image_count, is_featured FROM jiji_listings WHERE category = ? AND last_seen >= ? AND last_seen <= ? AND source IN ('JIJI','JUMIA')",
            arrayOf(category, (System.currentTimeMillis() - 7 * 86_400_000L).toString(), System.currentTimeMillis().toString())
        )

        val listings = mutableListOf<JijiScraper.ScrapedListing>()
        while (cursor.moveToNext()) {
            listings.add(JijiScraper.ScrapedListing(
                listingKey = cursor.getString(0),
                title = cursor.getString(1),
                priceUgx = if (cursor.isNull(2)) null else cursor.getInt(2),
                description = cursor.getString(3),
                sellerName = cursor.getString(4),
                sellerRating = if (cursor.isNull(5)) null else cursor.getFloat(5),
                location = cursor.getString(6),
                category = cursor.getString(7),
                imageCount = cursor.getInt(8),
                isFeatured = cursor.getInt(9) == 1
            ))
        }
        cursor.close()
        return listings
    }

    private fun getTrackedCategories(): List<String> {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT DISTINCT category FROM jiji_listings WHERE category IS NOT NULL AND category != ''", null
        )
        val categories = mutableListOf<String>()
        while (cursor.moveToNext()) {
            categories.add(cursor.getString(0))
        }
        cursor.close()
        return categories
    }

    private fun findHotProducts(listings: List<JijiScraper.ScrapedListing>): List<String> {
        // Count product name frequency
        val titleWords = listings.map { it.title.lowercase() }
            .flatMap { it.split(" ") }
            .filter { it.length > 3 }
            .groupBy { it }
            .mapValues { it.value.size }
            .toList()
            .sortedByDescending { it.second }
            .take(5)
            .map { it.first }

        return titleWords
    }

    private fun guessCategory(productTitle: String): String {
        val lower = productTitle.lowercase()
        return when {
            lower.contains("phone") || lower.contains("iphone") || lower.contains("samsung") || lower.contains("android") -> "Phones"
            lower.contains("laptop") || lower.contains("computer") || lower.contains("macbook") -> "Computers"
            lower.contains("tv") || lower.contains("television") -> "Electronics"
            lower.contains("sofa") || lower.contains("chair") || lower.contains("table") || lower.contains("furniture") -> "Furniture"
            lower.contains("dress") || lower.contains("shirt") || lower.contains("shoe") || lower.contains("fashion") -> "Fashion"
            lower.contains("cream") || lower.contains("beauty") || lower.contains("skin") || lower.contains("makeup") -> "Beauty"
            else -> "General"
        }
    }
}

data class MarketOpportunity(
    val category: String,
    val type: String,
    val description: String,
    val potentialRevenueUgx: Int,
    val confidence: Double
)
