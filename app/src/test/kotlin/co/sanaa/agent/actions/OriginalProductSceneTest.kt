package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OriginalProductSceneTest {
    private val styles=ProductAdTemplate.entries.filter { it.originalRelease }
    private val titles=listOf("Canvas Travel Backpack", "Stainless Steel Water Bottle 750ml", "Oak Dining Table",
        "Thermal\nMini\nPrinter", "Spot UV Business Cards - Raised Gloss Effect (350gsm)",
        "School Branding Pack for printing uniforms stationery and display items")
    @Before fun fonts()=SanaaFonts.initialize(ApplicationProvider.getApplicationContext())
    // Public synthetic fixtures deliberately vary aspect, transparency and texture.
    private fun photo(index:Int):Bitmap = Bitmap.createBitmap(if(index==2) 900 else 640,
        if(index==1) 900 else 640,Bitmap.Config.ARGB_8888).apply {
        if(index>=3) eraseColor(Color.rgb(226,220,207))
        val c=Canvas(this); val p=Paint(Paint.ANTI_ALIAS_FLAG)
        p.color=Color.rgb(35+index*25,80,120)
        c.drawRoundRect(width*.12f,height*.12f,width*.88f,height*.88f,35f,35f,p)
        p.color=Color.rgb(220,180,90)
        repeat(8) { i -> c.drawCircle(width*(.25f+i*.07f),height*(.3f+i*.045f),14f,p) }
    }
    private fun ad(style:ProductAdTemplate,title:String,channel:String)=AmaraAdSpec(
        title,"125,000/=","+256700000000","Sample Shop",template=style.id,
        format=if(channel=="groups") "photo" else "video",aspect=if(channel=="groups") "square" else "portrait",
        studio=JSONObject().put("channel",channel).put(ProductAdTemplate.ART_KEY,ProductAdTemplate.REVISION))
    private fun render(scene:OriginalProductScene,square:Boolean,t:Float)=Bitmap.createBitmap(720,
        if(square)720 else 1280,Bitmap.Config.ARGB_8888).also { scene.draw(Canvas(it),t) }

    @Test fun sixListingsAcrossAllChannelsHaveSafeHeavyTitlesAndDistinctExports() {
        val out=System.getenv("ORIGINAL_REVIEW_OUT")?.let { File(it).apply { mkdirs() } }
        for((i,title) in titles.withIndex()) {
            val source=photo(i)
            for(channel in AdStudioPolicy.channels.keys) {
                val square=channel=="groups"
                val images=styles.map { style ->
                    assertTrue(style.id in AdTemplateRegistry.ids(channel))
                    val spec=ad(style,title,channel)
                    val scene=OriginalProductScene(spec,listOf(source),style,square)
                    assertTrue(scene.title.lineCount in 1..2)
                    assertEquals(900,scene.title.paint.typeface.weight)
                    assertFalse(scene.title.paint.isFakeBoldText)
                    assertEquals("125,000/=",scene.price)
                    assertEquals(title,spec.headline)
                    assertEquals(30,AmaraMotionScene.durationSeconds(spec))
                    assertTrue(scene.image.contains(scene.heroRect()))
                    val image=render(scene,square,29f)
                    if(channel in setOf("groups","status")) out?.resolve("$i-${style.id}-$channel.png")?.outputStream()?.use {
                        image.compress(Bitmap.CompressFormat.PNG,100,it)
                    }
                    if(!square) {
                        val steady=render(scene,false,27f)
                        assertTrue("Steady close $style",image.sameAs(steady)); steady.recycle()
                        val detail=render(scene,false,8f)
                        val hero=render(scene,false,3f)
                        assertFalse("Genuine detail move $style",hero.sameAs(detail))
                        hero.recycle();detail.recycle()
                    }
                    image
                }
                assertFalse(images[0].sameAs(images[1]));assertFalse(images[1].sameAs(images[2]));assertFalse(images[0].sameAs(images[2]))
                images.forEach(Bitmap::recycle)
            }
            source.recycle()
        }
    }
    @Test fun previewsAndSquarePortraitExportsUseProductionComposition() {
        val source=photo(0)
        val bytes=java.io.ByteArrayOutputStream().use { source.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray() }
        for(style in styles) for(channel in listOf("groups","status")) {
            val spec=ad(style,"Canvas Travel Backpack",channel)
            val output=AmaraAdRenderer.render(bytes,spec)
            val bitmap=BitmapFactory.decodeByteArray(output,0,output.size)
            assertEquals(1080,bitmap.width);assertEquals(if(channel=="groups")1080 else 1920,bitmap.height)
            bitmap.recycle()
            assertTrue(AdStudioPreview.frames(spec,listOf(bytes),detailed=true).isNotEmpty())
        }
        source.recycle()
    }
    @Test fun registeredSamplesShowTheCompleteComposition() {
        val out=System.getenv("ORIGINAL_REVIEW_OUT")?.let { File(it).apply { mkdirs() } }
        for(style in styles) for(channel in listOf("groups","status")) {
            val bytes=AdStudioPreview.sample(channel,style.id)
            assertTrue(bytes.size>5000)
            out?.resolve("sample-${style.id}-$channel.jpg")?.writeBytes(bytes)
        }
        if(System.getenv("ORIGINAL_FILMS")=="1" && out!=null) {
            for(style in styles) NativeArtworkReviewVideo.write(ad(style,"Studio Headphones","status"),
                listOf(AdStudioPreview.samplePhoto()),out.resolve("${style.id}-30s.mp4"))
        }
    }

    @Test fun originalSoundtracksCoverThirtySecondsAndRemainDistinct() {
        val sounds=styles.map { style ->
            val pcm=ProductSound.samples(style,30,1)
            assertEquals(30*ProductSound.RATE*2,pcm.size)
            assertTrue(pcm.any { it.toInt()!=0 })
            pcm.contentHashCode()
        }
        assertEquals(3,sounds.distinct().size)
    }

    @Test fun allEighteenExistingDesignsRemainAlongsideThreeOriginals() {
        val existing=listOf("editorial","showcase","poster","gallery","typography","offer-ribbon","offer-spotlight",
            "sanaa-discovery","sanaa-annotation","sanaa-editorial","bright-catalogue","frosted-gallery",
            "sport-poster","midnight-glass","prism-glass","orbit-glass","depth-3d","kinetic-focus")
        for(channel in listOf("status","tiktok","youtube")) {
            assertEquals(existing+styles.map { it.id },AdTemplateRegistry.ids(channel))
        }
        assertEquals(21,AdTemplateRegistry.ids("groups").size)
    }
    @Test fun diagonalUsesOnlyTheBoundCataloguePriceWithOrWithoutAnActiveOffer() {
        val style=ProductAdTemplate.DIAGONAL
        val item=co.sanaa.agent.api.SokoListing("17","Canvas Backpack","Canvas travel backpack",125000,
            "Bags",1,0,2,"https://example.test/backpack.jpg",JSONObject().put("shop_scope","7:8"))
        val now=java.time.LocalDate.of(2026,12,15).atStartOfDay(AdPromotion.ZONE).toInstant().toEpochMilli()
        for(active in listOf(false,true)) {
            val options=AdStudioPolicy.defaults("status").put("templates",org.json.JSONArray(listOf(style.id)))
            val terms=AdPromotion(item.id,150000,125000,if(active)"2026-12-01" else "2026-11-01",
                if(active)"2026-12-31" else "2026-11-30")
            options.put("promotions",JSONObject().put(item.id,terms.toJson()))
            val base=AmaraAdSpec.from(item,businessName="Sample Shop",artworkTemplate=style.id)
            val prepared=AdStudioPolicy.apply(base,item,"status","7:8",1,options,style.id,now)
            assertEquals(active,prepared.promotion!=null)
            assertEquals(style,ProductAdTemplate.forArtwork(prepared))
            assertTrue(ProductAdTemplate.fullGallery(prepared))
            val source=photo(0)
            val scene=OriginalProductScene(prepared,listOf(source),style,false)
            assertEquals(AmaraAdSpec.price(item),scene.price)
            source.recycle()
        }
    }

    @Test fun impossibleUnbrokenTitleFailsWithoutClippingAndNoOfferIsInvented() {
        val source=photo(0)
        for(style in styles) {
            assertThrows(IllegalArgumentException::class.java) {
                OriginalProductScene(ad(style,"X".repeat(150),"status"),listOf(source),style,false)
            }
            val spec=ad(style,"Backpack","status")
            val scene=OriginalProductScene(spec,listOf(source),style,false)
            assertNull(spec.promotion)
            assertEquals(spec.price,scene.price)
            assertEquals("WhatsApp +256700000000",scene.action)
            val youtube=ad(style,"Backpack","youtube").copy(motion=AmaraMotionPlan("kinetic","Backpack","Canvas","Interested?","description",placement="youtube"),youtubeLinkFree=true)
            val shorts=OriginalProductScene(youtube,listOf(source),style,false)
            assertEquals("Search Soko 24",shorts.action)
            val withPhone=render(shorts,false,29f)
            val withoutPhone=render(OriginalProductScene(youtube.copy(whatsapp=null),
                listOf(source),style,false),false,29f)
            assertTrue(withPhone.sameAs(withoutPhone))
            withPhone.recycle();withoutPhone.recycle()
        }
        source.recycle()
    }
}
