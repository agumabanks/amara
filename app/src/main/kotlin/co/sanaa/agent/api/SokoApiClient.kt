package co.sanaa.agent.api

import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Reads Soko projections from Amara's server-side SELECT-only database bridge.
 * It never calls the Soko API and intentionally exposes no database write path.
 */
class SokoApiClient(private val config: SecureConfig, private val identity: () -> co.sanaa.agent.core.TerminalShopIdentity = { error("Verified Terminal identity is required") }) {
    private val client = OkHttpClient.Builder().dns(BackendDns.forUrl { config.backendUrl }).connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).callTimeout(45, TimeUnit.SECONDS).build()

    /** Explicit owner diagnostic; makes no change and does not resume automation. */
    suspend fun inspectTerminalShop(): Map<String, Any> {
        val shop=identity()
        val listings=getArray("listings", manualInspection=true)
        return mapOf("shop" to shop.name, "scope" to shop.scope, "listingCount" to listings.size,
            "sampleTitles" to listings.take(5).map { it.optString("title") })
    }

    suspend fun activeListings(): List<SokoListing> = getArray("listings").mapNotNull(::parseListing)

    suspend fun commerceProfile(): JSONObject = getArray("commerce").firstOrNull() ?: JSONObject()
    suspend fun recentOrders(): List<JSONObject> = getArray("orders")

    /** Authenticated bridge applies the registered business scope server-side. */
    private fun usableService(row: JSONObject) =
        !row.isNull("id") && row.optString("id").isNotBlank() &&
            (row.opt("title") as? String)?.isNotBlank() == true &&
            row.optString("currency").equals("UGX", true)

    suspend fun publishedServices(): List<JSONObject> = getArray("services").filter(::usableService)

    /** Only inventory reconciliation needs proof of an empty catalogue. An empty
     * filtered list alone can also mean malformed or unsupported service rows. */
    internal suspend fun inventoryServices(): List<JSONObject> =
        getArray("services", inventory = true)

    /** Products and services share rotation, but preserve distinct IDs and routes. */
    suspend fun promotableOfferings(): List<SokoListing> {
        val scope = identity().scope
        val products = activeListings()
        val services = publishedServices()
        check(identity().scope == scope && (products.map { it.raw } + services).all { it.optString("shop_scope") == scope }) {
            "Terminal shop changed between products and services; combined catalogue discarded"
        }
        return products + services.map { service ->
        SokoListing(
            id = "service:${service.getString("id")}", title = service.getString("title"),
            description = service.optString("description", service.optString("summary")),
            priceUgx = service.optLong("base_price"), category = "Services",
            photoCount = if (service.optString("image_url").isNotBlank()) 1 else 0,
            viewCount = service.optInt("view_count"), stock = null,
            imageUrl = service.optString("image_url").takeIf { it.isNotBlank() && it != "null" },
            raw = JSONObject(service.toString()).put("offering_type", "SERVICE"),
        )
    }

    }

    /** Same-shop context only; these are not competitor observations. */
    suspend fun sameShopListings(category: String): List<SokoListing> = activeListings()
        .filter { category.isNotBlank() && it.category.equals(category, ignoreCase = true) }

    suspend fun unreadMessages(): List<SokoMessage> = getArray("messages")
        .filter { it.isNull("read_at") }
        .map { json ->
            SokoMessage(
                json.optString("id"),
                "Buyer ${json.optString("buyer_id")}",
                json.optString("message"),
                json.optString("conversation_id"),
                json,
            )
        }

    suspend fun pendingOrders(): List<JSONObject> = getArray("orders")
        .filter { it.optString("delivery_status").lowercase() !in setOf("delivered", "cancelled") }

    /** Soko remains read-only; customer replies must be performed through phone UI automation. */
    suspend fun reply(threadId: String, message: String): Boolean = false

    suspend fun listing(id: String): SokoListing? = activeListings().firstOrNull { it.id == id }

    suspend fun isHealthy(): Boolean = runCatching { activeListings(); true }.getOrDefault(false)

    private suspend fun getArray(resource: String, manualInspection: Boolean = false, inventory: Boolean = false): List<JSONObject> = withContext(Dispatchers.IO) {
        check(manualInspection || config.ownerAllowsWork()) { "Amara is off by owner request" }
        if (config.agentToken.isBlank() || config.deviceId.isBlank()) {
            throw IllegalStateException("Agent is not registered")
        }
        val shop = identity()
        val collected = mutableListOf<JSONObject>()
        var afterId = 0L
        do {
        currentCoroutineContext().ensureActive()
        check(manualInspection || config.ownerAllowsWork()) { "Amara is off by owner request" }
        val pageIdentity = identity()
        check(pageIdentity.scope == shop.scope) { "Terminal shop changed during catalogue pagination" }
        val url = "${config.backendUrl.trimEnd('/')}/soko/$resource?device_id=${config.deviceId}&after_id=$afterId"
        val request = Request.Builder().url(url).get()
            .header("Authorization", "Bearer ${config.agentToken}")
            .header("Accept", "application/json")
            .header("X-Terminal-Identity", pageIdentity.assertion)
            .header("X-Amara-Seasonal","1")
            .build()
        run {
            // A reply deadline must cancel the socket/body read, rather than wait
            // for the bridge's much longer general-purpose HTTP timeout.
            val (response,body)=cancellableExchange(client.newCall(request))
            currentCoroutineContext().ensureActive()
            if (response.code == 429) throw SokoRateLimited(SokoRateLimited.delayMs(response.header("Retry-After")))
            if (!response.isSuccessful) throw IllegalStateException("Soko database bridge returned HTTP ${response.code}")
            val responseJson=JSONObject(body)
            val confirmed=responseJson.getJSONObject("shop_identity")
            check(confirmed.getLong("seller_id")==shop.sellerId && confirmed.getLong("shop_id")==shop.shopId && identity().scope==shop.scope) { "Terminal shop changed during the request; old content discarded" }
            val array = if (inventory) responseJson.getJSONArray("data") else responseJson.optJSONArray("data") ?: JSONArray()
            if (inventory) {
                check(resource == "services" && (0 until array.length()).all { usableService(array.getJSONObject(it)) }) {
                    "Service inventory contains an unreadable listing"
                }
                if (array.length() == 0) {
                    check(responseJson.optString("resource") == resource &&
                        responseJson.optString("data_source") == "soko_database_readonly" &&
                        responseJson.has("next_after_id") && responseJson.isNull("next_after_id") &&
                        (!responseJson.has("success") || responseJson.opt("success") == true) && responseJson.isNull("error") &&
                        responseJson.isNull("errors")) { "Service inventory was not confirmed empty" }
                }
            }
            collected += (0 until array.length()).mapNotNull { array.optJSONObject(it)?.put("shop_scope",shop.scope)?.put("shop_name",shop.name) }
            val next = if (responseJson.isNull("next_after_id")) 0L else responseJson.optLong("next_after_id")
            check(next == 0L || (next > afterId && array.length() > 0)) { "Catalogue pagination did not advance" }
            afterId = next
        }
        } while (afterId > 0L)
        collected.distinctBy { it.optString("id").ifBlank { it.toString() } }
    }

    private fun parseListing(json: JSONObject?): SokoListing? {
        json ?: return null
        val id = json.optString("id")
        if (id.isBlank()) return null
        val photos = json.optString("photos").split(',').filter(String::isNotBlank)
        return SokoListing(
            id = id,
            title = json.optString("title"),
            description = json.optString("description"),
            priceUgx = json.optLong("price_ugx"),
            category = json.optString("category", json.optString("category_id")),
            photoCount = photos.size.coerceAtLeast(if (json.optString("image_path").isBlank()) 0 else 1),
            viewCount = json.optInt("view_count"),
            stock = if (json.has("current_stock")) json.optInt("current_stock") else null,
            imageUrl = json.optString("image_url").takeIf { it.isNotBlank() },
            raw = json,
        )
    }
}
