package co.sanaa.agent.core.promote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.api.SokoListing
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PromotePreviewTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val draft = PromoteCampaign("weekend", "Weekend", "7", listOf("8"), 1L, 24 * 3600000L, 4,
        listOf("a", "b").map { PromoteTarget(PromoteDestination.WHATSAPP_GROUPS, it, "device") },
        discount = PromoteDiscount("Offer", "10% off"), shopScope = "11:12")
    private val item = SokoListing("7", "Office chair", "Blue fabric.", 120000, "Furniture", 1, 0, 2,
        "https://soko24.co/chair.jpg", JSONObject().put("slug", "office-chair").put("shop_scope", "11:12"))

    @Test fun fourthAdRendersWithSupportingListingAndDoesNotBindOrClaimPublication() = runBlocking {
        MockWebServer().use { server ->
            val image = Bitmap.createBitmap(480, 360, Bitmap.Config.ARGB_8888)
            // The product renderer rejects empty swatches. Use a simple chair silhouette.
            image.eraseColor(Color.WHITE)
            android.graphics.Canvas(image).apply {
                val paint = android.graphics.Paint().apply { color = Color.BLUE }
                drawRoundRect(60f,25f,419f,165f,18f,18f,paint)
                drawRect(85f,145f,109f,325f,paint)
                drawRect(370f,145f,394f,325f,paint)
                drawRect(63f,195f,417f,225f,paint)
            }
            val bytes = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
            image.recycle()
            server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
            val primary = item.copy(imageUrl = server.url("/chair.jpg").toString())
            val support = item.copy(id = "8", title = "Office desk",
                raw = JSONObject().put("slug", "office-desk").put("shop_scope", draft.shopScope))
            val actions = AccessibilityActions(context)
            PromoteCampaignStore(context).use { store ->
                assertTrue(store.save(draft))
                val preview = PromotePreview.render(store, draft, 3, listOf(primary, support), "Furniture", "",
                    { "Office Chair" }, actions::previewGroupPhoto)
                val jpeg = preview["image"] as ByteArray
                val rendered = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
                assertEquals(1080, rendered.width)
                assertEquals(1080, rendered.height)
                rendered.recycle()
                assertEquals("b", preview["targetId"])
                assertEquals(18 * 3600000L, preview["offsetMillis"])
                val caption = preview["caption"] as String
                assertTrue(caption.contains("Also available: Office desk"))
                assertTrue(caption.contains("Offer: 10% off"))
                assertTrue(store.slots(draft.id).isEmpty())
                assertFalse(context.filesDir.resolve("whatsapp-bound-media").exists())
                val saved = requireNotNull(store.campaign(draft.id))
                assertEquals(PromoteStatus.DRAFT, saved.status)
                assertEquals("Office Chair", PromoteCreativeBuilder.reviewedHeadline(saved, primary))
                val again = PromotePreview.render(store, saved, 3, listOf(primary, support), "Furniture", "",
                    { error("Preview should reuse the selected headline") }, actions::previewGroupPhoto)
                assertArrayEquals(jpeg, again["image"] as ByteArray)
                assertEquals(1, server.requestCount)
            }
        }
    }

    @Test fun draftEditRetainsIdentityAndInvalidatesStalePreviewsAndActivation() {
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(draft))
            assertTrue(store.rememberPreview(draft, "Office Chair"))
            val changes = draft.copy(name = "Summer", createdAtMillis = 12L, startsAtMillis = 100L)
            assertFalse(store.updateDraft(changes.copy(shopScope = "13:14"), 0))
            assertTrue(store.updateDraft(changes, 0))
            assertEquals(draft.copy(name = "Summer", revision = 1), store.campaign(draft.id))
            assertFalse(store.updateDraft(draft, 0))
            assertFalse(store.rememberPreview(draft, "Office Chair"))
            assertFalse(store.setStatus(draft.id, PromoteStatus.ACTIVE, 0))
            assertTrue(store.setStatus(draft.id, PromoteStatus.ACTIVE, 1))
            assertFalse(store.updateDraft(changes, 1))
            assertTrue(store.setStatus(draft.id, PromoteStatus.PAUSED, 1))
            assertFalse(store.updateDraft(changes, 1))
            assertEquals(1, store.campaigns().size)
        }
    }

    @Test fun offerFromAnotherShopCannotBeSubstitutedAndAnInvalidSlotCannotRender() {
        val other = item.copy(raw = JSONObject().put("slug", "office-chair").put("shop_scope", "11:99"))
        assertNull(PromoteCreativeBuilder.build(draft, PromoteSchedule.slots(draft).first(), other))
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(draft))
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    PromotePreview.render(store, draft, 4, listOf(item), "Furniture", "",
                        { throw AssertionError() }, { _, _ -> throw AssertionError() })
                }
            }
            assertEquals(draft, store.campaign(draft.id))
        }
    }
}
