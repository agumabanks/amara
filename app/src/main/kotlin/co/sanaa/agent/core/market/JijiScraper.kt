package co.sanaa.agent.core.market

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppScreenSnapshot
import co.sanaa.agent.core.InteractionKind

/**
 * JijiScraper — Uses accessibility automation to read Jiji listings.
 * Scrapes product data, prices, sellers from the Jiji app.
 */
class JijiScraper(
    private val context: Context,
    private val db: MarketDatabase,
    private val actions: AccessibilityActions
) {
    companion object {
        const val PACKAGE_JIJI = "com.olx.ssa.ug"  // Jiji Uganda package
        const val NAME = "jiji_scraper"
        private val CARD_BADGES = setOf("ENTERPRISE", "Popular", "Verified", "Promoted", "Sponsored")
    }

    data class ScrapedListing(
        val listingKey: String,
        val title: String,
        val priceUgx: Int?,
        val description: String,
        val sellerName: String,
        val sellerRating: Float?,
        val location: String,
        val category: String,
        val imageCount: Int,
        val isFeatured: Boolean
    )

    /**
     * Check if Jiji is installed.
     */
    fun isInstalled(): Boolean {
        return actions.isAppInstalled("jiji")
    }

    /**
     * Open Jiji app.
     */
    suspend fun openJiji(): Boolean {
        if (!isInstalled()) return false
        return actions.openAppByName("jiji")
    }

    /**
     * Scrape a category page. Returns number of listings scraped.
     */
    @Volatile var lastFailure = ""
        private set
    private fun failed(stage: String): Boolean {
        lastFailure = stage
        android.util.Log.w("JijiScraper", "Stopped at $stage; package=${actions.snapshot().packageName}")
        return false
    }

    suspend fun scrapeCategory(category: String, maxItems: Int = 20): Int {
        lastFailure = ""
        if (!openJiji() || actions.waitForForegroundPackage(PACKAGE_JIJI) == null) { failed("foreground"); return 0 }
        var ready = false
        repeat(20) {
            if (!ready) {
                val screen = actions.snapshot()
                ready = isHome(screen) || screen.visibleText.any(::isPriceLine)
                if (!ready) kotlinx.coroutines.delay(300)
            }
        }
        if (!openCategoryResults(category)) return 0

        return collectResults(category,maxItems)
    }

    private suspend fun collectResults(category: String,maxItems: Int): Int {
        val listings = linkedMapOf<String, ScrapedListing>()
        var scrollCount = 0
        val maxScrolls = (maxItems / 5) + 1  // Assume ~5 items per screen

        while (scrollCount < maxScrolls && listings.size < maxItems) {
            val screen = actions.snapshot()
            if(screen.packageName != PACKAGE_JIJI) { failed("results_foreground_lost"); break }
            val cards=actions.visibleJijiCards()
            val visibleItems = if(cards.isNotEmpty()) cards.mapNotNull { card ->
                val title=card["title"].orEmpty().trim();val price=parsePrice(card["price"].orEmpty())
                if(title.length<4 || price==null || price<=0) null else {
                    val seller=card["seller"].orEmpty().ifBlank { "Unknown" };val location=card["location"].orEmpty()
                    ScrapedListing("jiji:"+co.sanaa.agent.core.ContentHashing.hash("$title|$seller|$location|$category"),
                        title,price,"",seller,null,location,category,1,false)
                }
            } else parseListingsFromScreen(screen,category).map { it.copy(sellerName="Unknown") }
            visibleItems.forEach { listings[it.listingKey] = it }

            if (!actions.scrollDown()) break
            actions.pause(InteractionKind.SCROLL_SETTLE)
            scrollCount++
        }

        // Store in database
        val now = System.currentTimeMillis()
        val writableDb = db.writableDatabase
        for (listing in listings.values.take(maxItems)) {
            upsertListing(writableDb, listing, now)
        }

        return listings.size.coerceAtMost(maxItems)
    }

    /**
     * Scrape search results for a query.
     */
    suspend fun scrapeSearch(query: String, maxItems: Int = 20): Int {
        lastFailure=""
        val term=query.trim()
        if(term.isBlank() || term.length>120) { failed("search_query_invalid");return 0 }
        if (!openJiji() || actions.waitForForegroundPackage(PACKAGE_JIJI,25_000)==null) { failed("search_foreground");return 0 }
        // An observed optional sign-in sheet is dismissed, never accepted. Do not
        // navigate back through the app while its initial catalogue is loading.
        for(attempt in 0 until 24) {
            val screen=actions.snapshot()
            if(screen.contains("Use your account for Jiji.ug") && screen.contains("Sign-in options")) {
                actions.globalBack();actions.pause(InteractionKind.TAP_SETTLE)
            } else if(screen.packageName==PACKAGE_JIJI && (isHome(screen) || actions.hasEditableField() || screen.visibleText.any(::isPriceLine))) break
            kotlinx.coroutines.delay(500)
        }
        repeat(6) {
            if(actions.snapshot().packageName!=PACKAGE_JIJI) { failed("search_foreground_lost");return 0 }
            if(actions.hasEditableField() || actions.clickViewId("com.olx.ssa.ug:id/cvSearch") ||
                actions.clickExactLabel("Search", "Search Jiji", "What are you looking for?", "I am looking for…")) {
                actions.pause(InteractionKind.TYPE_SETTLE)
                for(wait in 0 until 12) { if(actions.hasEditableField()) break;kotlinx.coroutines.delay(250) }
                if(!actions.submitJijiSearch(term)) { failed("search_submit_unavailable");return 0 }
                repeat(24) {
                    val result=actions.snapshot()
                    if(result.packageName!=PACKAGE_JIJI) { failed("search_foreground_lost");return 0 }
                    if(searchResultsMatch(result,term) && result.visibleText.any(::isPriceLine)) return collectResults(term,maxItems)
                    kotlinx.coroutines.delay(250)
                }
                failed("search_results_unverified");return 0
            }
            actions.globalBack();actions.pause(InteractionKind.TAP_SETTLE)
        }
        failed("search_control_unavailable");return 0
    }

    internal fun searchResultsMatch(screen: WhatsAppScreenSnapshot,query: String): Boolean =
        screen.packageName==PACKAGE_JIJI && screen.visibleText.any {
            it.trim().equals(query.trim(),true) || it.trim().equals("Search: ${query.trim()}",true)
        }

    /**
     * Parse listings from current screen.
     */
    private suspend fun openCategoryResults(category: String): Boolean {
        repeat(6) {
            val screen = actions.snapshot()
            if (screen.packageName != PACKAGE_JIJI) return failed("category_stage_3")
            if (screen.contains("Search in $category") && screen.contains("Found") &&
                screen.visibleText.any(::isPriceLine)) return true
            if (isHome(screen)) return@repeat
            if (!actions.globalBack()) return failed("category_stage_7")
            actions.pause(InteractionKind.TAP_SETTLE)
        }

        if (!isHome(actions.snapshot())) return failed("category_stage_11")
        if (category.equals("Printers & Scanners", true)) {
            if (!actions.clickExactLabel("Electronics")) return failed("category_stage_13")
            actions.pause(InteractionKind.NETWORK_CONTENT)
        }

        repeat(8) {
            if (actions.clickFullyVisibleLabel(category)) {
                actions.pause(InteractionKind.NETWORK_CONTENT)
                val result = actions.snapshot()
                repeat(20) {
                    val settled = actions.snapshot()
                    if (settled.packageName == PACKAGE_JIJI && settled.visibleText.any(::isPriceLine)) return true
                    kotlinx.coroutines.delay(300)
                }
                return failed("category_stage_26")
            }
            if (!actions.scrollDown()) return failed("category_stage_28")
            actions.pause(InteractionKind.SCROLL_SETTLE)
        }
        return failed("category_stage_31")
    }


    private fun isHome(screen: WhatsAppScreenSnapshot): Boolean =
        screen.contains("What are you looking for?") && screen.contains("Trending")

    internal fun parseListingsFromScreen(screen: WhatsAppScreenSnapshot, category: String): List<ScrapedListing> {
        val listings = mutableListOf<ScrapedListing>()
        val textItems = screen.visibleText.filter { it.isNotBlank() }

        // Current Jiji Uganda cards expose: price, title, location/details,
        // badges, then seller. Anchor on a currency line so ad counts and
        // filter values cannot be mistaken for listing prices.
        textItems.indices.filter { isPriceLine(textItems[it]) }.forEach { priceIndex ->
            val priceText = textItems[priceIndex]
            val title = textItems.getOrNull(priceIndex + 1)?.trim().orEmpty()
            val location = textItems.getOrNull(priceIndex + 2)?.trim().orEmpty()
            val price = parsePrice(priceText)
            if (price != null && title.length > 3 && location.isNotBlank()) {
                val sellerName = textItems
                    .drop(priceIndex + 3)
                    .take(4)
                    .firstOrNull { it !in CARD_BADGES && !isPriceLine(it) }
                    ?: "Unknown"
                val identity = "$title|$location|$category"
                    .lowercase()
                    .replace("\\s+".toRegex(), " ")
                listings.add(ScrapedListing(
                    listingKey = "jiji:${identity.hashCode().toUInt().toString(16)}",
                    title = title,
                    priceUgx = price,
                    description = "",
                    sellerName = sellerName,
                    sellerRating = null,
                    location = location,
                    category = category,
                    imageCount = 1,
                    isFeatured = false
                ))
            }
        }

        return listings.distinctBy { it.listingKey }
    }

    private fun isPriceLine(text: String): Boolean =
        (text.contains("USh", true) || text.contains("UGX", true)) && parsePrice(text) != null

    /**
     * Parse price from text like "UGX 85,000" or "85000" or "85k".
     */
    private fun parsePrice(text: String): Int? {
        val cleaned = text.replace("[^\\d.]".toRegex(), "")
        if (cleaned.isBlank()) return null

        // Handle "85k" format
        if (text.contains("k", true)) {
            return (cleaned.toDoubleOrNull()?.times(1000))?.toInt()
        }

        return cleaned.toIntOrNull()
    }

    private fun upsertListing(db: SQLiteDatabase, listing: ScrapedListing, now: Long) {
        // Check if exists
        val cursor = db.rawQuery(
            "SELECT id, price_ugx FROM jiji_listings WHERE listing_key = ?",
            arrayOf(listing.listingKey)
        )

        if (cursor.moveToFirst()) {
            val id = cursor.getLong(0)
            val oldPrice = cursor.getInt(1)

            // Update last_seen
            db.execSQL(
                "UPDATE jiji_listings SET last_seen = ?, price_ugx = ?, scraped_at = ? WHERE id = ?",
                arrayOf(now, listing.priceUgx, now, id)
            )

            // Record price change
            if (oldPrice != listing.priceUgx) {
                db.execSQL(
                    "INSERT INTO price_history(listing_key, price_ugx, recorded_at) VALUES (?, ?, ?)",
                    arrayOf(listing.listingKey, listing.priceUgx.toString(), now.toString())
                )
            }
        } else {
            // Insert new listing
            db.execSQL(
                """INSERT INTO jiji_listings 
                   (listing_key, title, price_ugx, description, seller_name, seller_rating, 
                    location, category, image_count, is_featured, source, scraped_at, first_seen, last_seen)
                   VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'JIJI', ?, ?, ?)""",
                arrayOf(
                    listing.listingKey, listing.title, listing.priceUgx?.toString(),
                    listing.description, listing.sellerName, listing.sellerRating?.toString(),
                    listing.location, listing.category, listing.imageCount.toString(),
                    if (listing.isFeatured) "1" else "0", now.toString(), now.toString(), now.toString()
                )
            )
        }
        cursor.close()
        if(listing.priceUgx != null && listing.priceUgx > 0) db.execSQL(
            "INSERT INTO price_history(listing_key,price_ugx,recorded_at) SELECT ?,?,? WHERE NOT EXISTS(SELECT 1 FROM price_history WHERE listing_key=? AND recorded_at>=?)",
            arrayOf(listing.listingKey,listing.priceUgx,now,listing.listingKey,now-24*3_600_000L))
    }

    /**
     * Get total listings in database.
     */
    fun getTotalListings(): Int {
        return db.readableDatabase.rawQuery("SELECT COUNT(*) FROM jiji_listings WHERE source='JIJI'", null)
            .use { if(it.moveToFirst()) it.getInt(0) else 0 }
    }

    /**
     * Get listings by category.
     */
    fun getListingsByCategory(category: String, limit: Int = 50): List<ScrapedListing> {
        val cursor = db.readableDatabase.rawQuery(
            "SELECT listing_key, title, price_ugx, description, seller_name, seller_rating, location, category, image_count, is_featured FROM jiji_listings WHERE category = ? ORDER BY scraped_at DESC LIMIT ?",
            arrayOf(category, limit.toString())
        )

        val listings = mutableListOf<ScrapedListing>()
        while (cursor.moveToNext()) {
            listings.add(ScrapedListing(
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
}
