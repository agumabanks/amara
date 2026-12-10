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

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class SanaaSceneTest {
    @Before fun fonts() { SanaaFonts.initialize(ApplicationProvider.getApplicationContext()) }
    private fun sample(template:String, square:Boolean=false) = AmaraAdSpec(
        "Studio headphones","100,000/= per piece","+256700000000","Sample merchant",
        template=template,format=if(square)"photo" else "video",aspect=if(square)"square" else "portrait",
        catalogueTitle="Over-ear Studio Headphones with Copper Details",
        motion=if(square)null else AmaraMotionPlan("photo-reveal","Studio headphones","Over-ear headphones.","Ask about your order.","description"))
    private fun image(ad:AmaraAdSpec) = AdStudioPreview.frames(ad,listOf(AdStudioPreview.samplePhoto()),detailed=true)

    @Test fun everyOriginalIdRemainsAvailableAndEveryNewDefinitionIsExplicit() {
        for(channel in AdStudioPolicy.channels.keys) {
            val ids=AdStudioPolicy.templates(channel)
            assertEquals(10,ids.size);assertEquals(ids.size,ids.distinct().size)
            assertTrue(ids.containsAll(AdTemplateRegistry.legacy(channel)))
            assertEquals(3,AdTemplateRegistry.forChannel(channel).count {it.isNew})
            val defaults=AdStudioPolicy.defaults(channel).getJSONArray("templates").toString()
            assertFalse(defaults.contains("sanaa-"))
        }
    }
    @Test fun newScenesAreDistinctUseGenuineSecondViewsAndHoldTheCompleteClose() {
        val photo=BitmapFactory.decodeByteArray(AdStudioPreview.samplePhoto(),0,AdStudioPreview.samplePhoto().size)
        try {
            val stills=mutableSetOf<Int>()
            for(template in AdTemplateRegistry.sanaa.map {it.id}) {
                stills+=image(sample(template,true)).single().contentHashCode()
                val ad=sample(template)
                assertEquals(8,AmaraMotionScene.durationSeconds(ad))
                val scene=AmaraMotionScene(ad,listOf(photo))
                val first=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                val last=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                try {
                    scene.draw(Canvas(first),4.05f);scene.draw(Canvas(last),7.95f)
                    assertTrue("Close must be steady for four seconds",first.sameAs(last))
                    scene.draw(Canvas(last),0f);assertFalse(first.sameAs(last))
                    val hidden=image(ad.copy(price="",studio=JSONObject().put("showPrice",false)))
                    assertFalse(image(ad).last().contentEquals(hidden.last()))
                } finally {first.recycle();last.recycle()}
            }
            assertEquals(3,stills.size)
            assertEquals(15,AmaraMotionScene.durationSeconds(sample("editorial")))
        } finally {photo.recycle()}
    }
    @Test fun detailCoordinatesRequireTheInspectedIdentityAndImageNotJustAToyKeyword() {
        val matching=sample("sanaa-annotation").copy(catalogueTitle="Blue doctors kit",
            gallery=listOf("https://example.test/kit-${SanaaPhotoEvidence.DOCTOR_FRONT}.jpg"))
        assertTrue(SanaaPhotoEvidence.doctorFront(matching))
        assertFalse(SanaaPhotoEvidence.doctorFront(matching.copy(catalogueTitle="Swimming Goggles")))
        assertFalse(SanaaPhotoEvidence.doctorFront(matching.copy(gallery=listOf("https://example.test/other.jpg"))))
        assertNull(SanaaPhotoEvidence.sourceHash(matching.copy(template="poster"),matching.gallery.first()))
        val goggles=matching.copy(catalogueTitle="Black Green Swimming Goggles",
            gallery=listOf("https://example.test/goggles-${SanaaPhotoEvidence.GOGGLES_FRONT}.jpg"))
        assertTrue(SanaaPhotoEvidence.gogglesFront(goggles))
        assertTrue(SanaaPhotoEvidence.reviewedPrimary(goggles))
        assertFalse(SanaaPhotoEvidence.gogglesFront(goggles.copy(catalogueTitle="Backpack")))
        val conflict=sample("sanaa-discovery").copy(catalogueTitle="Full white chef coat",
            gallery=listOf("https://soko24.co/uploads/all/AEDmC3PE1GqEkRRFBvolDwSn4NebTW6wQvY5JlSY.jpg"),
            motion=sample("sanaa-discovery").motion!!.copy(direction="kinetic"))
        assertThrows(IllegalArgumentException::class.java) {image(conflict)}
    }
    @Test fun customPensRemainPhotographicWhileAnAbstractServiceDoesNotUseItsCoverAsProjectProof() {
        val source=Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        val bytes=java.io.ByteArrayOutputStream().use {stream ->source.compress(Bitmap.CompressFormat.PNG,100,stream);stream.toByteArray()}
        source.recycle()
        fun bluePixels(title:String):Int {
            val ad=sample("sanaa-discovery",true).copy(offeringType="SERVICE",catalogueTitle=title)
            val frame=AdStudioPreview.frames(ad,listOf(bytes),detailed=true).single()
            val im=BitmapFactory.decodeByteArray(frame,0,frame.size)
            try {return (0 until im.height).sumOf {y ->(0 until im.width).count {x ->
                val color=im.getPixel(x,y);Color.blue(color)>220 && Color.red(color)<30 && Color.green(color)<30
            }}} finally {im.recycle()}
        }
        assertTrue(bluePixels("Branded Pens")>30_000)
        assertEquals(0,bluePixels("Logo Design Services"))
    }
    @Test fun longNamesQualifiedPricesMissingPhoneAndServicesRenderWithoutInventingFacts() {
        for(template in AdTemplateRegistry.sanaa.map {it.id}) {
            for(square in listOf(true,false)) {
                val ad=sample(template,square).copy(catalogueTitle="Personalised Corporate Conference Notebooks with Merchant Branding",
                    price="From 100,000/= per piece",whatsapp=null)
                assertTrue(image(ad).isNotEmpty())
                val service=ad.copy(offeringType="SERVICE",catalogueTitle="Logo design and brand identity",
                    studio=JSONObject().put("sanaa_fact","Logo design and brand identity."))
                assertTrue(image(service).isNotEmpty())
                assertThrows(IllegalStateException::class.java) {
                    image(ad.copy(studio=JSONObject().put("showLink",false)))
                }
            }
        }
    }
    @Test fun productionReviewUsesExternalVerifiedAssetsAndNeverWritesCustomerMediaIntoGit() {
        val brief=System.getenv("SANAA_REVIEW_BRIEF")?.let { JSONObject(File(it).readText()) }
        val assets=brief?.getJSONArray("assets")
        val photos=if(assets==null)listOf(AdStudioPreview.samplePhoto()) else (0 until assets.length()).map { n ->
            val row=assets.getJSONObject(n);File(row.getString("file")).readBytes().also {
                assertEquals(row.getString("sha256"),BoundTikTokMedia.sha256(it))
            }
        }
        val out=System.getenv("SANAA_REVIEW_OUTPUT")?.let {File(it).apply {mkdirs()}}
        out?.resolve("template-catalogue.json")?.writeText(co.sanaa.agent.core.AdStudioService.templateChannels().toString(2))
        val item=if(brief==null)null else {
            val rows=requireNotNull(assets)
            val urls=(0 until rows.length()).map {rows.getJSONObject(it).getString("source")}
            val raw=JSONObject().put("shop_name",brief.getString("merchant")).put("shop_scope","7:8")
                .put("slug",java.net.URI(brief.getJSONObject("offer_provenance").getString("listing_url")).path.substringAfterLast('/'))
                .put("offering_type",brief.optString("offering_type","PRODUCT")).put("pricing_type",brief.optString("pricing_type","fixed"))
                .put("gallery_urls",org.json.JSONArray(urls)).put("unit",brief.optString("unit").removePrefix("per "))
            co.sanaa.agent.api.SokoListing("review",brief.getString("product"),brief.optString("description"),brief.getLong("price_ugx"),
                brief.optString("category"),1,0,null,urls.first(),raw)
        }
        fun prepared(template:String,channel:String):AmaraAdSpec {
            if(item==null)return sample(template,channel=="groups")
            val basic=AmaraAdSpec.from(item,brief!!.optString("phone"),brief.getString("merchant"),artworkTemplate=template)
            val art=AmaraCreativeDirector.forChannel(basic,item,if(channel=="groups")AmaraCreativeDirector.Channel.WHATSAPP_GROUP else AmaraCreativeDirector.Channel.TIKTOK,0)
            val options=AdStudioPolicy.defaults(channel).put("templates",org.json.JSONArray(listOf(template)))
            return AdStudioPolicy.finishArtwork(AdStudioPolicy.apply(art,item,channel,"7:8",1,options,template),channel)
        }
        for(template in AdTemplateRegistry.sanaa.map {it.id}) {
            val base=prepared(template,"tiktok")
            val square=AmaraAdRenderer.render(photos,base.copy(aspect="square",format="photo",motion=null))
            val portrait=AmaraAdRenderer.render(photos,base.copy(format="photo",motion=null))
            assertFalse(square.contentEquals(portrait))
            out?.resolve("$template-square.jpg")?.writeBytes(square)
            out?.resolve("$template-portrait.jpg")?.writeBytes(portrait)
            if(template==AdTemplateRegistry.sanaa.first().id && out!=null) {
                for(channel in listOf("groups","tiktok")) for(legacy in AdTemplateRegistry.legacy(channel)) {
                    val square=channel=="groups"
                    out.resolve("$legacy-${if(square)"square" else "portrait"}.jpg").writeBytes(
                        AmaraAdRenderer.render(photos,prepared(legacy,channel).copy(format="photo",motion=null)))
                }
            }
            AdStudioPreview.frames(base,photos,detailed=true).forEachIndexed {n,bytes -> out?.resolve("$template-frame-$n.jpg")?.writeBytes(bytes) }
            if(out!=null && System.getenv("SANAA_EXPORT_VIDEO")=="1") exportVideo(base,photos,out.resolve("$template.mp4"))
        }
    }
    private fun exportVideo(ad:AmaraAdSpec,encoded:List<ByteArray>,file:File) {
        val photos=encoded.map {BitmapFactory.decodeByteArray(it,0,it.size)}
        val scene=AmaraMotionScene(ad,photos)
        val bitmap=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);val canvas=Canvas(bitmap)
        val pixels=IntArray(720*1280);val rgb=ByteArray(pixels.size*3)
        val process=ProcessBuilder("ffmpeg","-v","error","-nostdin","-y","-f","rawvideo","-pix_fmt","rgb24","-s","720x1280",
            "-r","24","-i","-","-an","-c:v","libx264","-preset","veryfast","-threads","2","-crf","19","-pix_fmt","yuv420p",
            "-movflags","+faststart",file.absolutePath).redirectError(File(file.parentFile,"${ad.template}-encode.log")).start()
        try {
            process.outputStream.use {stream ->
                repeat(8*24) {frame ->
                    scene.draw(canvas,frame/24f);bitmap.getPixels(pixels,0,720,0,0,720,1280)
                    pixels.forEachIndexed {i,v ->rgb[i*3]=(v shr 16).toByte();rgb[i*3+1]=(v shr 8).toByte();rgb[i*3+2]=v.toByte()}
                    stream.write(rgb)
                }
            }
            assertEquals(0,process.waitFor())
        } finally {process.destroy();bitmap.recycle();photos.forEach(Bitmap::recycle)}
    }
}
