package co.sanaa.agent.core.growth

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.TikTokProductContent
import org.json.JSONObject

/** Records business work as attempts and verified outcomes, never as invented revenue. */
class GrowthStore(private val context: Context) : SQLiteOpenHelper(context, "amara_growth.db", null, 1), java.io.Closeable {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE promotions (work_key TEXT PRIMARY KEY, audience TEXT NOT NULL, listing_id TEXT NOT NULL, offering_type TEXT NOT NULL, created_at INTEGER NOT NULL, outcome TEXT NOT NULL)")
        db.execSQL("CREATE TABLE reports (id INTEGER PRIMARY KEY CHECK(id=1), payload TEXT NOT NULL, updated_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE reply_results (work_key TEXT PRIMARY KEY, latency_ms INTEGER NOT NULL, outcome TEXT NOT NULL, updated_at INTEGER NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    data class Promotion(val listingId: String, val type: String)
    fun history(audience: String): List<Promotion> = readableDatabase.rawQuery(
        "SELECT listing_id, offering_type FROM promotions WHERE audience=? GROUP BY listing_id, offering_type ORDER BY MAX(created_at) DESC", arrayOf(audience),
    ).use { c -> buildList { while (c.moveToNext()) add(Promotion(c.getString(0), c.getString(1))) } }

    fun verifiedHistory(audience: String): List<Promotion> = readableDatabase.rawQuery(
        "SELECT listing_id, offering_type FROM promotions WHERE audience=? AND outcome='VERIFIED' GROUP BY listing_id, offering_type ORDER BY MAX(created_at) DESC", arrayOf(audience),
    ).use { c -> buildList { while (c.moveToNext()) add(Promotion(c.getString(0), c.getString(1))) } }

    fun unresolvedListingIds(audience: String): Set<String> {
        val rows=readableDatabase.rawQuery(
            "SELECT work_key,listing_id FROM promotions WHERE audience IN (?,?) AND outcome='UNCERTAIN'",arrayOf(audience,legacyTikTokAudience(audience)),
        ).use { c->buildList { while(c.moveToNext())add(c.getString(0) to c.getString(1)) } }
        if(!audience.startsWith("tiktok:") || rows.isEmpty())return rows.map{it.second}.toSet()
        val archive=co.sanaa.agent.core.OwnerBacklogArchive(context)
        return co.sanaa.agent.core.AmaraMemory(context).use { memory ->
            rows.filterNot { (key,_) ->
                val receipt=memory.findSideEffectTransaction(key)
                receipt!=null && receipt.capability==co.sanaa.agent.core.CapabilityIds.POST_TIKTOK && archive.contains(receipt)
            }.map{it.second}.toSet()
        }
    }

    /** Verified exposure controls coverage; attempt recency prevents one broken item monopolizing it. */
    fun selectForAudience(listings: List<SokoListing>, audience: String,
        inquiryCounts: Map<String, Int> = emptyMap(), trendingListingIds: Set<String> = emptySet(),
        requireMedia: Boolean = true, random: (Int) -> Int = { kotlin.random.Random.nextInt(it) },
    ): SokoListing? {
        val unresolved = unresolvedListingIds(audience)
        val verified = verifiedHistory(audience)
        // A new cadence key must not turn the same recently published product
        // into a fresh opportunity. Filter before BOTH model and local fallback
        // selection, persist across restart, and keep shops isolated.
        val recentPublished = recentTikTokListingIds(audience)
        val recentMediaFailures = if(requireMedia) recentMediaRejections(audience) else emptySet()
        val candidates = listings.distinctBy { it.id }.filter {
            it.id !in unresolved && it.id !in recentPublished && mediaFingerprint(it) !in recentMediaFailures && it.stock != 0 && it.title.isNotBlank() &&
                (!requireMedia || TikTokProductContent.isEligible(it))
        }
        val unseen = candidates.filter { candidate -> verified.none { it.listingId == candidate.id } }
        val attempts = history(audience).map { it.listingId }
        val neverAttempted = unseen.filter { it.id !in attempts }
        val pool = when {
            neverAttempted.isNotEmpty() -> neverAttempted
            unseen.isNotEmpty() -> {
                val oldest = unseen.maxOf { attempts.indexOf(it.id) }
                unseen.filter { attempts.indexOf(it.id) == oldest }
            }
            else -> candidates
        }
        return select(pool, verified, inquiryCounts, trendingListingIds, requireMedia, random)
    }

    fun recentTikTokListingIds(audience: String): Set<String> =
        if (!audience.startsWith("tiktok:")) emptySet() else readableDatabase.rawQuery(
            "SELECT DISTINCT listing_id FROM promotions WHERE audience IN (?,?) AND outcome='VERIFIED' AND created_at>=?",
            arrayOf(audience, legacyTikTokAudience(audience), (System.currentTimeMillis() - 6 * 60 * 60 * 1000L).toString()),
        ).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    fun bind(key: String, audience: String, listing: SokoListing) {
        writableDatabase.execSQL("INSERT OR IGNORE INTO promotions VALUES (?, ?, ?, ?, ?, 'PREPARED')",
            arrayOf<Any>(key, audience, listing.id, typeOf(listing), System.currentTimeMillis()))
    }
    fun outcome(key: String, outcome: String) = writableDatabase.execSQL(
        "UPDATE promotions SET outcome=? WHERE work_key=?", arrayOf(outcome, key))
    /** Reversible photo failure is attempt history, never delivery or an unresolved upload.
     * Recording it lets untouched offerings take the next turn after a restart. */
    fun recordMediaRejection(workKey: String, audience: String, listing: SokoListing) {
        val key = "media:$workKey:${mediaFingerprint(listing)}"
        bind(key, audience, listing)
        outcome(key, "MEDIA_REJECTED")
    }

    /** A later layout can use a different subset of the same photos. Preserve
     * attempt recency without excluding the entire listing from the next slot. */
    fun recordLayoutRejection(workKey: String, audience: String, listing: SokoListing) {
        val key = "layout:$workKey:${mediaFingerprint(listing)}"
        bind(key, audience, listing)
        outcome(key, "LAYOUT_REJECTED")
    }

    private fun mediaFingerprint(listing:SokoListing):String =
        co.sanaa.agent.actions.BoundTikTokMedia.sha256(
            listOf(listing.id,listing.title,listing.imageUrl.orEmpty(),
                listing.raw.optJSONArray("gallery_urls")?.toString().orEmpty(),
                listing.raw.optJSONArray(co.sanaa.agent.modules.StudioCatalogue.GALLERY)?.toString().orEmpty(),
                co.sanaa.agent.modules.AmaraMotionPlan.CONVERSION_VERSION).joinToString("\u0000").toByteArray())

    /** Applies even to previously successful items. A changed photo/title/version
     * is immediately eligible; unchanged failed media is retried after one hour. */
    private fun recentMediaRejections(audience:String,now:Long=System.currentTimeMillis()):Set<String> =
        readableDatabase.rawQuery("SELECT work_key FROM promotions WHERE audience=? AND outcome='MEDIA_REJECTED' AND created_at>=? AND created_at<=?",
            arrayOf(audience,(now-60*60_000L).toString(),now.toString())).use { c ->
            buildSet { while(c.moveToNext()) add(c.getString(0).substringAfterLast(':')) }
        }

    fun recordReply(key: String, observedAt: Long, outcome: String) {
        if (observedAt <= 0) return
        val now = System.currentTimeMillis()
        writableDatabase.execSQL("INSERT OR REPLACE INTO reply_results VALUES (?, ?, ?, ?)",
            arrayOf<Any>(key, (now - observedAt).coerceAtLeast(0), outcome, now))
    }
    fun saveReport(report: JSONObject) = writableDatabase.execSQL("INSERT OR REPLACE INTO reports VALUES (1, ?, ?)",
        arrayOf<Any>(report.toString(), System.currentTimeMillis()))
    fun report(): JSONObject = readableDatabase.rawQuery("SELECT payload FROM reports WHERE id=1", null).use {
        if (it.moveToFirst()) JSONObject(it.getString(0)) else JSONObject()
    }
    fun dashboard(): Map<String, Any> {
        val since = System.currentTimeMillis() - 7 * 86_400_000L
        val promotions = readableDatabase.rawQuery("SELECT outcome, COUNT(*) FROM promotions WHERE created_at>=? GROUP BY outcome", arrayOf(since.toString())).use {
            buildMap<String, Int> { while (it.moveToNext()) put(it.getString(0), it.getInt(1)) }
        }
        val replies = readableDatabase.rawQuery("SELECT outcome, COUNT(*), AVG(latency_ms) FROM reply_results WHERE updated_at>=? GROUP BY outcome", arrayOf(since.toString())).use {
            buildList { while (it.moveToNext()) add(mapOf("outcome" to it.getString(0), "count" to it.getInt(1), "averageLatencySeconds" to it.getDouble(2) / 1000)) }
        }
        val verifiedLatencies = readableDatabase.rawQuery("SELECT latency_ms FROM reply_results WHERE updated_at>=? AND outcome='DONE' ORDER BY latency_ms", arrayOf(since.toString())).use {
            buildList<Long> { while(it.moveToNext()) add(it.getLong(0)) }
        }
        val saved = report()
        val scope = runCatching { co.sanaa.agent.core.TerminalShopIdentity.readFresh(context).scope }.getOrNull()
        val report = if (MarketGrowthReview.reportMatchesScope(saved,scope)) saved else JSONObject()

        return mapOf("promotionOutcomes" to promotions, "replyOutcomes" to replies,
            "verifiedReplyP95Seconds" to (if(verifiedLatencies.isEmpty()) "UNKNOWN" else verifiedLatencies[(kotlin.math.ceil(verifiedLatencies.size * .95).toInt()-1).coerceAtLeast(0)] / 1000.0),
            "review" to report.optString("summary", "Waiting for market and catalogue review"),
            "listingPlans" to jsonRows(report.optJSONArray("decisions")),
            "sourcingBriefs" to jsonRows(report.optJSONArray("sourcingBriefs")),
            "reviewedAt" to report.optLong("generatedAt"), "revenueStatus" to "Only confirmed orders/payments count as revenue")
    }

    private fun jsonRows(rows: org.json.JSONArray?): List<Map<String, Any>> = buildList {
        if (rows != null) for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            add(row.keys().asSequence().associateWith { row.get(it) })
        }
    }

    companion object {
        fun tikTokAudience(shop:String,profile:String):String {
            require(shop.matches(Regex("[1-9][0-9]*:[1-9][0-9]*")))
            require(profile.matches(Regex("@[A-Za-z0-9._]{2,40}")))
            return "tiktok:$shop:${profile.lowercase()}"
        }
        internal fun legacyTikTokAudience(audience:String)=
            if(audience.matches(Regex("tiktok:[1-9][0-9]*:[1-9][0-9]*:@[A-Za-z0-9._]{2,40}")))
                audience.substringBeforeLast(":") else audience
        fun groupAudience(shopScope: String, groupId: String): String {
            require(shopScope.isNotBlank() && groupId.isNotBlank())
            return "wa-group:$shopScope:$groupId"
        }

        fun typeOf(listing: SokoListing) = if (listing.raw.optString("offering_type") == "SERVICE") "SERVICE" else "PRODUCT"
        /** Cycle through unseen offerings before recycling; category share follows the eligible catalogue. */
        fun select(listings: List<SokoListing>, history: List<Promotion>, inquiryCounts: Map<String, Int> = emptyMap(), trendingListingIds: Set<String> = emptySet(), requireMedia: Boolean = true, random: (Int) -> Int = { kotlin.random.Random.nextInt(it) }): SokoListing? {
            val usable = listings.distinctBy { it.id }.filter { it.stock != 0 && it.title.isNotBlank() && (!requireMedia || TikTokProductContent.isEligible(it)) }
            if (usable.isEmpty()) return null
            val recentIds = history.map { it.listingId }
            val recentRanks = mutableMapOf<String, Int>()
            recentIds.forEachIndexed { index, id -> recentRanks.putIfAbsent(id, index) }
            var pool = usable.filter { it.id !in recentRanks }
            if (pool.isEmpty()) {
                val last = history.firstOrNull()?.listingId
                val eligible = usable.filter { it.id != last }.ifEmpty { usable }
                val oldest = eligible.maxOf { recentRanks.getValue(it.id) }
                pool = eligible.filter { recentRanks.getValue(it.id) == oldest }
            }
            // Alternation overweights a small product category in service-heavy catalogues.
            // Draw from the complete coverage pool; never invent a missing category.
            val otherType = pool
            // Explore one time in four; otherwise prefer evidenced demand within the
            // rotation pool. Counts are qualified inquiries, never fabricated sales.
            val explore = (inquiryCounts.isEmpty() && trendingListingIds.isEmpty()) || random(4).coerceIn(0,3) == 0
            val best = otherType.maxOf { inquiryCounts[it.id] ?: 0 }
            val demandRanked = if (explore || best == 0) otherType else otherType.filter { (inquiryCounts[it.id] ?: 0) == best }
            val ranked = if (explore) demandRanked else demandRanked.filter { it.id in trendingListingIds }.ifEmpty { demandRanked }
            return ranked[random(ranked.size).coerceIn(0, ranked.lastIndex)]
        }
    }
}
