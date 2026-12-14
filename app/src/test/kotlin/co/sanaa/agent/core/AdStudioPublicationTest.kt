package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoApiClient
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class AdStudioPublicationTest {
    private fun setup(server:MockWebServer):Pair<AdStudioSettings,SokoApiClient> {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ad_studio",Context.MODE_PRIVATE).edit().clear().commit()
        val config=SecureConfig(context,useEncryptedPrefs=false).apply {
            agentToken="synthetic-token";deviceId="synthetic-device";backendUrl=server.url("/api/agent").toString().trimEnd('/')
        }
        return AdStudioSettings(context) to SokoApiClient(config) {TerminalShopIdentity(7,8,"Sample shop",Long.MAX_VALUE,"synthetic-proof")}
    }
    private fun item()=SokoListing("17","Sample product","Catalogue fact.",4900,"Food",1,0,8,
        "https://soko24.co/sample.jpg",JSONObject().put("shop_scope","7:8").put("slug","sample"))
    private fun response(data:String)=MockResponse().setBody("""{"shop_identity":{"seller_id":7,"shop_id":8},"data":$data}""")
    @Test fun terminalDeliveryReachesCaptionsAndChangedTermsHoldTheOriginalCreative()=runBlocking {
        MockWebServer().use {server ->
            var fee=4000
            server.dispatcher=object:Dispatcher() {override fun dispatch(request:RecordedRequest):MockResponse =
                response("""[{"shop":{"verification_status":1},"seller_delivery_enabled":1,"radius_max_km":5,"delivery":{"enabled":1,"origin_lat":0.3,"origin_lng":32.5,"radius_km":3,"pricing_mode":"flat","base_fee":$fee}}]""")}
            server.start();val (settings,soko)=setup(server);val ad=AmaraAdSpec.from(item(),"+256700000000","Sample shop")
            val prepared=settings.prepareCurrent("7:8","groups","fresh",item(),ad,"Original caption",soko)
            assertTrue(prepared.caption.startsWith("Original caption"));assertTrue(prepared.caption.contains("Within 3 km"));assertTrue(prepared.caption.contains("4,000/="))
            val payload=JSONObject().put("shop_scope","7:8").put("listing_id","17").put("ad",prepared.ad.toJson())
            val original=payload.toString();assertNull(settings.publicationReason(payload,soko))
            fee=5000;assertNotNull(settings.publicationReason(payload,soko));assertEquals(original,payload.toString())
            val channels=settings.read("7:8").getJSONObject("channels");channels.getJSONObject("groups").put("showDelivery",false)
            settings.save("7:8",0,channels)
            val hidden=settings.prepareCurrent("7:8","groups","next",item(),ad,"original",soko)
            assertFalse(hidden.caption.contains("Delivery"));assertEquals("",hidden.ad.deliveryAreas)
        }
    }
    @Test fun currentProductCampaignHoldsAChangedPricePhotoOrIdentity() = runBlocking {
        MockWebServer().use { server ->
            var price = 4900
            var stock = 8
            var image = "one"
            var title = "Sample product"
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    if (request.path!!.contains("/listings?"))
                        response("""[{"id":"17","title":"$title","price_ugx":$price,"current_stock":$stock,"image_url":"https://soko24.co/$image.jpg"}]""")
                    else response("[]")
            }
            server.start()
            val (settings, soko) = setup(server)
            val listing = soko.promotableOfferings().single()
            val template = ProductAdTemplate.DEPTH.id
            val channels = settings.read("7:8").getJSONObject("channels")
            val options = channels.getJSONObject("status").put("templates", org.json.JSONArray(listOf(template)))
            settings.save("7:8",0,channels)
            val base = AmaraAdSpec.from(listing, artworkTemplate=template)
            val ad = AdStudioPolicy.apply(base,listing,"status","7:8",1,options,template)
            val payload = JSONObject().put("shop_scope","7:8").put("listing_id","17").put("ad",ad.toJson())
            val before = payload.toString()
            assertNull(settings.publicationReason(payload,soko))
            val wrongPhoto=JSONObject(before).put("image_url","https://example.test/unrelated.jpg")
            assertNotNull(settings.publicationReason(wrongPhoto,soko))
            val wrongContact=JSONObject(before)
            wrongContact.getJSONObject("ad").put("whatsapp","+256700000000")
            assertNotNull(settings.publicationReason(wrongContact,soko))
            val changedDetails=JSONObject(before)
            changedDetails.getJSONObject("ad").getJSONObject("studio")
                .put(StudioCatalogue.DETAILS,org.json.JSONArray().put("Material  Steel"))
            assertNotNull(settings.publicationReason(changedDetails,soko))
            val previous=JSONObject(before)
            previous.getJSONObject("ad").getJSONObject("studio").apply {
                remove("product_artwork")
                put(ProductAdTemplate.ART_KEY,ProductAdTemplate.PREVIOUS)
                put("product_snapshot",AdStudioPolicy.productSnapshot(listing,this))
            }
            assertNull(settings.publicationReason(previous,soko))
            price++
            assertNotNull(settings.publicationReason(payload,soko))
            price--
            stock = 1
            assertNotNull(settings.publicationReason(payload,soko))
            stock = 8
            image = "two"
            assertNotNull(settings.publicationReason(payload,soko))
            image = "one"
            title = "Another product"
            assertNotNull(settings.publicationReason(payload,soko))
            assertEquals(before,payload.toString())
        }
    }

    @Test fun freshPromotionPriceChangeStopsDispatchAndUnrelatedAdsNeedNoExtraCatalogueRead()=runBlocking {
        MockWebServer().use {server ->
            var price=4900
            server.dispatcher=object:Dispatcher() {override fun dispatch(request:RecordedRequest):MockResponse =
                if(request.path!!.contains("/listings?"))response("""[{"id":"17","title":"Sample product","price_ugx":$price,"current_stock":8}]""")
                else response("[]")}
            server.start();val (settings,soko)=setup(server)
            val day=java.time.LocalDate.now(AdPromotion.ZONE)
            val ad=AmaraAdSpec.from(item()).copy(promotion=AdPromotion("17",8500,4900,day.toString(),day.plusDays(1).toString()),availability="8 available")
            val payload=JSONObject().put("shop_scope","7:8").put("listing_id","17").put("ad",ad.toJson())
            assertNull(settings.publicationReason(payload,soko));price=5000
            assertNotNull(settings.publicationReason(payload,soko))
            val count=server.requestCount
            assertNull(settings.publicationReason(JSONObject().put("shop_scope","7:8").put("ad",AmaraAdSpec.from(item()).toJson()),soko))
            assertEquals(count,server.requestCount)
        }
    }
}
