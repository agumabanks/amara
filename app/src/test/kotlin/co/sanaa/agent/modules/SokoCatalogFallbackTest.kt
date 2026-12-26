package co.sanaa.agent.modules

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.api.SokoApiClient
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.SecureConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SokoCatalogFallbackTest {
    @Test fun productShopNeedsExplicitScopedEvidenceOfNoPublishedServices() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SecureConfig(context, useEncryptedPrefs = false)
        val empty = """{"shop_identity":{"seller_id":12,"shop_id":34},"resource":"services","data_source":"soko_database_readonly","next_after_id":null,"data":[]}"""
        val products = """{"shop_identity":{"seller_id":12,"shop_id":34},"data":[{"id":"1","title":"Test chair","price_ugx":123}]}"""
        MockWebServer().use { server ->
            server.start()
            config.agentToken = "test-token"
            config.deviceId = "test-device"
            config.backendUrl = server.url("/agent").toString().trimEnd('/')
            ChatStore(context).use { store ->
                val api = SokoApiClient(config) { co.sanaa.agent.core.TerminalShopIdentity(12, 34, "Test shop", Long.MAX_VALUE, "test-assertion") }
                val module = SokoCatalogModule(AccessibilityActions(context), store, backend = api)
                suspend fun sync(services: String, listings: String = products): SokoCatalogModule.SyncResult {
                    server.enqueue(MockResponse().setBody(listings))
                    server.enqueue(MockResponse().setBody(services))
                    return module.syncAll()
                }
                val verified = sync(empty)
                assertTrue(verified.complete)
                assertEquals(1, verified.productsSynced)
                assertEquals(0, verified.servicesSynced)
                for (response in listOf(
                    empty.replace("34", "35"), empty.replace("services", "orders"),
                    empty.replace("soko_database_readonly", "other"), empty.replace("data", "missing"),
                    empty.replace("null", "12"), empty.replace("[]", "null"),
                    empty.replace("[]", "[null]"), empty.replace("[]", "[{}]"),
                    empty.replace("[]", """[{"id":2,"title":"Test","currency":"USD"}]"""),
                    empty.replace("[]", """[],"error":"unavailable"""")
                )) {
                    val result = sync(response)
                    assertTrue(result.success)
                    assertFalse(response, result.complete)
                    assertNotNull(result.serviceFailure)
                }
                val missing = sync(empty, "{}")
                assertFalse(missing.complete)
                assertFalse(missing.success)
                assertNotNull(missing.productFailure)
            }
        }
    }

    @Test fun unavailableTerminalUsesAuthenticatedProductsAndServicesWithoutPin() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = SecureConfig(context, useEncryptedPrefs = false)
        MockWebServer().use { server ->
            server.start()
            config.agentToken = "test-token"
            config.deviceId = "test-device"
            config.backendUrl = server.url("/agent").toString().trimEnd('/')
            server.enqueue(MockResponse().setBody("""{"shop_identity":{"seller_id":12,"shop_id":34},"data":[{"id":"1","title":"Test chair","price_ugx":123}]}"""))
            server.enqueue(MockResponse().setBody("""{"shop_identity":{"seller_id":12,"shop_id":34},"data":[{"id":"2","title":"Test design","base_price":456,"currency":"UGX"}]}"""))
            ChatStore(context).use { store ->
                val result = SokoCatalogModule(AccessibilityActions(context), store, backend = SokoApiClient(config) { co.sanaa.agent.core.TerminalShopIdentity(12, 34, "Test shop", Long.MAX_VALUE, "test-assertion") }).syncAll()
                assertTrue(result.complete)
                assertEquals(1, result.productsSynced)
                assertEquals(1, result.servicesSynced)
                assertTrue(store.getProducts().any { it.contains("Test chair") })
                assertTrue(store.getServices().any { it.contains("Test design") })
            }
            for (resource in listOf("listings", "services")) {
                val request = server.takeRequest()
                assertEquals("/agent/soko/$resource?device_id=test-device&after_id=0", request.path)
                assertEquals("Bearer test-token", request.getHeader("Authorization"))
                assertEquals("GET", request.method)
            }
        }
    }
}
