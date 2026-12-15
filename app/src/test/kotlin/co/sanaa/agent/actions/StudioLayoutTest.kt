package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioLayoutTest {
    @Before fun initFonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())

    private fun example(style:ProductAdTemplate, channel:String="groups") = AmaraAdSpec(
        "School Branding Pack","From 1,200,000/=","+256700000000","Example Shop",
        template=style.id,offeringType="SERVICE",format=if(channel=="groups") "photo" else "video",
        aspect=if(channel=="groups") "square" else "portrait",
        studio=JSONObject().put("channel",channel).put(ProductAdTemplate.ART_KEY,ProductAdTemplate.FIRST_STUDIO))

    private fun photo(w:Int=480,h:Int=474,transparent:Boolean=false) =
        Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply {
            if(!transparent) eraseColor(Color.WHITE)
            val brush=Paint(Paint.ANTI_ALIAS_FLAG)
            val canvas=Canvas(this)
            brush.color=Color.RED
            canvas.drawOval(w*.08f,h*.08f,w*.92f,h*.92f,brush)
            brush.color=Color.BLUE
            repeat(10) { i -> canvas.drawRect(w*(.28f+i*.04f),h*.32f,w*(.3f+i*.04f),h*.67f,brush) }
        }

    @Test fun sameSceneFillsTheSquareWithoutLossOrStretching() {
        val shot=photo()
        val scene=ProductPhotography.studio(listOf(shot),emptyList(),false).single()
        assertFalse(scene.isolated)
        assertEquals(Rect(0,0,480,474),scene.bounds)
        for(style in ProductAdTemplate.entries) {
            if(style.originalRelease) {
                val spec=example(style).copy(studio=JSONObject().put("channel","groups").put(ProductAdTemplate.ART_KEY,ProductAdTemplate.ORIGINAL_REVISION))
                val scene530=OriginalProductScene(spec,listOf(shot),style,true)
                val bounds=scene530.heroRect()
                assertTrue(style.id,scene530.image.contains(bounds))
                assertEquals(480f/474,bounds.width()/bounds.height(),.001f)
                val fit=minOf(scene530.image.width()/480f,scene530.image.height()/474f)
                assertTrue(style.id,bounds.width() >= 480f*fit*.91f)
                assertTrue(bounds.bottom<=553f && bounds.top>=63f+scene530.title.height)
                continue
            }
            val artwork=StudioCampaign(example(style),listOf(shot),style,true)
            val hero=artwork.hero
            val area=hero.width()*hero.height()/(720*720)
            assertTrue("$style $area",area in 0.595f..0.75f)
            assertEquals(480f/474,hero.width()/hero.height(),.001f)
            assertTrue(artwork.layout.blocks.values.none { RectF.intersects(it,hero) })
        }
        shot.recycle()
    }

    @Test fun transparentSourcesAndSellerPhotosHaveDifferentBoundaries() {
        val native=photo(640,640,true)
        val authored=photo(640,640)
        val tiny=photo(310,220)
        val flat=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val uncertain=native.copy(Bitmap.Config.ARGB_8888,true).apply {
            Canvas(this).drawRect(0f,0f,100f,320f,Paint())
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProductPhotography.studio(listOf(tiny,flat,uncertain),emptyList(),false)
        }
        assertTrue(ProductPhotography.studio(listOf(tiny,native),emptyList(),false).single().isolated)
        assertFalse(ProductPhotography.studio(listOf(authored,authored,flat),emptyList(),false).single().isolated)
        assertFalse(ProductPhotography.studio(listOf(native),emptyList(),true).single().isolated)
        listOf(native,authored,tiny,flat,uncertain).forEach { it.recycle() }
    }

    @Test fun phoneRotationAndTransparencySurvivePhotoPreparation() {
        val camera=photo(480,640)
        camera.setPixel(0,0,Color.GREEN)
        val rotation=android.media.ExifInterface.ORIENTATION_ROTATE_90
        val upright=StudioPhotoSignals.upright(camera,rotation)
        assertEquals(640,upright.width)
        assertEquals(480,upright.height)
        assertEquals(Color.GREEN,upright.getPixel(639,0))
        val id="https://example.test/phone.jpg"
        StudioPhotoSignals.observe(id,camera,rotation)
        assertEquals(640f/480,StudioPhotoSignals.profile(id)!!.ratio,.001f)
        camera.recycle()
        upright.recycle()

        val cutout=photo(640,640,true)
        val png=java.io.ByteArrayOutputStream().use { out ->
            assertTrue(cutout.compress(Bitmap.CompressFormat.PNG,100,out))
            out.toByteArray()
        }
        cutout.recycle()
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.start()
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(png)))
            val actions=AccessibilityActions(ApplicationProvider.getApplicationContext())
            val image=actions.normalizedPhotoBytes(server.url("/photo.png").toString(),5,null,true)
            val decoded=BitmapFactory.decodeByteArray(image,0,image.size)
            assertEquals(0,Color.alpha(decoded.getPixel(0,0)))
            assertTrue(ProductPhotography.studio(listOf(decoded),emptyList(),false).single().isolated)
            decoded.recycle()
        }
    }

    @Test fun safeMarginsIncludeActionRailAndAllPriceTerms() {
        val style=ProductAdTemplate.PRISM
        for (channel in AdStudioPolicy.channels.keys) for(theme in listOf("light","dark")) {
            val square=channel=="groups"
            val light=StudioLight(style,square,theme,Color.BLUE,true)
            for (price in listOf("From 1,200,000/=","123,456,789,000/= per metre","Ask for a quote","USD 40","")) {
                val ad=example(style,channel).copy(price=price)
                ad.studio!!.put("showPrice",price.isNotEmpty())
                val layout=StudioLayout(ad,style,square,light)
                assertEquals(price.isNotEmpty(),layout.blocks.containsKey("price"))
                for ((name,block) in layout.blocks) {
                    assertTrue("$channel $name $block",layout.safe.contains(block))
                    if(channel=="youtube" || channel=="tiktok") {
                        assertTrue(block.right<=599f && block.bottom<=1043f && block.top>=101f)
                    }
                    assertFalse(RectF.intersects(block,layout.image))
                }
            }
        }
        val light=StudioLight(style,true,"light",Color.RED,true)
        assertThrows(IllegalArgumentException::class.java) {
            StudioLayout(example(style).copy(headline="W".repeat(240)),style,true,light)
        }
        val label=ProductDirection.display("Packaging Design (Box or Pouch Dieline)",true,true)
        assertEquals("Packaging Design",label.headline)
        assertEquals("Box or Pouch Dieline",label.identity)
    }

    @Test fun photoCuesGuideEligibleDesignsAndPreserveOlderRevisions() {
        val listing=SokoListing("10","Canvas carry bag","",35000,"",1,0,1,"https://example.test/a.jpg",JSONObject())
        val choices=listOf("prism-glass","orbit-glass")
        val bright=photo()
        val dark=photo(480,760).apply { Canvas(this).drawColor(0xbb000055.toInt()) }
        fun pick(image:Bitmap):String {
            StudioPhotoSignals.observe(listing.imageUrl!!,image)
            val cues=requireNotNull(StudioPhotoSignals.profile(listing.imageUrl))
            assertEquals(image.width.toFloat()/image.height,cues.ratio,.001f)
            return ProductDirection.ranked(listing,"groups",choices,photo=cues).first()
        }
        assertEquals("prism-glass",pick(bright))
        assertEquals("orbit-glass",pick(dark))
        assertNull(StudioPhotoSignals.profile("https://example.test/b.jpg"))
        val ad=example(ProductAdTemplate.ORBIT)
        assertTrue(ProductAdTemplate.studio(ad))
        ad.studio!!.put(ProductAdTemplate.ART_KEY,ProductAdTemplate.PREVIOUS)
        assertFalse(ProductAdTemplate.studio(ad))
        assertEquals("product-motion-v7",ProductAdTemplate.revision(ad))
        assertEquals("product-motion-v6",ProductAdTemplate.revision(ad.copy(studio=null)))
        bright.recycle()
        dark.recycle()
    }

    @Test fun copyAndPhotoBindingSurvivesChannelCleaningButRejectsChanges() {
        val style=ProductAdTemplate.ORBIT.id
        val listing=SokoListing("10","Canvas shoulder bag","Cotton strap.",35000,"",1,0,1,
            "https://example.test/a.jpg",JSONObject().put("whatsapp_number","+256700000000"))
        for (channel in AdStudioPolicy.channels.keys) {
            val placement=when(channel) {
                "groups" -> AmaraCreativeDirector.Channel.WHATSAPP_GROUP
                "status" -> AmaraCreativeDirector.Channel.STATUS
                else -> AmaraCreativeDirector.Channel.TIKTOK
            }
            val base=AmaraCreativeDirector.forChannel(AmaraAdSpec.from(listing,artworkTemplate=style),listing,placement,0)
            val opts=AdStudioPolicy.defaults(channel).put("templates",JSONArray(listOf(style)))
            val prepared=AdStudioPolicy.finishArtwork(AdStudioPolicy.apply(base,listing,channel,"1:2",1,opts,style),channel)
            val ad=if(channel=="youtube") co.sanaa.agent.core.shorts.YouTubeLinkPolicy.artwork(prepared) else prepared
            val url=listing.imageUrl!!
            assertTrue(channel,AdStudioPolicy.artworkMatches(ad.toJson(),url))
            assertFalse(AdStudioPolicy.artworkMatches(ad.toJson(),"https://example.test/b.jpg"))
            for (key in listOf("headline","whatsapp","price","brand","catalogue_title")) {
                assertFalse(key,AdStudioPolicy.artworkMatches(ad.toJson().put(key,"changed"),url))
            }
            val swapped=ad.toJson().put("gallery",JSONArray(listOf("https://example.test/b.jpg")))
            assertFalse(AdStudioPolicy.artworkMatches(swapped,url))
            val fact=ad.toJson()
            fact.getJSONObject("studio").put("product_fact","Replacement fact")
            assertFalse(AdStudioPolicy.artworkMatches(fact,url))
        }
    }
}
