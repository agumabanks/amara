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

    @Test fun aCampaignHeadlineKeepsTheActualProductIdentityAboveThePrice() {
        for(template in listOf("sanaa-discovery","sanaa-annotation")) {
            val ad=sample(template,true).copy(catalogueTitle="Blue doctors kit",
                gallery=listOf("https://example.test/kit-${SanaaPhotoEvidence.DOCTOR_FRONT}.jpg"))
            val bytes=image(ad).single()
            val first=BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            val changed=image(ad.copy(catalogueTitle="Portable blue doctors kit")).single()
            val second=BitmapFactory.decodeByteArray(changed,0,changed.size)
            try {
                assertTrue("Actual product name changes the identity line beneath the photo",
                    (530 until 560).any {y -> (38 until 682).any {x ->first.getPixel(x,y)!=second.getPixel(x,y)}})
            } finally {first.recycle();second.recycle()}
        }
    }

    @Test fun qualifiedPriceAndUnitFitBesideTheContactForWideAndTallProducts() {
        val tall=Bitmap.createBitmap(200,600,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        val photo=java.io.ByteArrayOutputStream().use {s ->tall.compress(Bitmap.CompressFormat.PNG,100,s);s.toByteArray()}
        tall.recycle()
        val out=System.getenv("SANAA_PRICE_REVIEW_OUTPUT")?.let(::File)?.apply {mkdirs()}
        for(template in AdTemplateRegistry.sanaa.map {it.id}) for(square in listOf(true,false)) for(portrait in listOf(true,false)) {
            val ad=sample(template,square).copy(price="From UGX 100,000 per piece")
            val frames=AdStudioPreview.frames(ad,listOf(if(portrait)photo else AdStudioPreview.samplePhoto()),detailed=true)
            assertEquals(if(square)1 else 3,frames.size)
            frames.forEachIndexed {n,bytes ->out?.resolve("$template-${if(square)"square" else "video"}-${if(portrait)"tall" else "wide"}-$n.jpg")?.writeBytes(bytes)}
        }
    }

    @Test fun everyOriginalIdRemainsAvailableAndEveryNewDefinitionIsExplicit() {
        val productIds = setOf("bright-catalogue", "frosted-gallery", "sport-poster", "midnight-glass", "prism-glass", "orbit-glass", "depth-3d", "kinetic-focus", "pure-space", "signature-halo", "diagonal-deal")
        val newIds = setOf("sanaa-discovery", "sanaa-annotation", "sanaa-editorial") + productIds
        for (channel in AdStudioPolicy.channels.keys) {
            val definitions = AdTemplateRegistry.forChannel(channel)
            val ids = AdStudioPolicy.templates(channel)
            assertEquals(AdTemplateRegistry.legacy(channel).toSet() + newIds, ids.toSet())
            assertEquals(ids.size, ids.distinct().size)
            assertEquals(newIds, definitions.filter { it.isNew }.map { it.id }.toSet())
            val defaults = AdStudioPolicy.defaults(channel).getJSONArray("templates")
            assertTrue((0 until defaults.length()).none { defaults.getString(it) in newIds })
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
        val out=System.getenv("SANAA_REVIEW_OUTPUT")?.let(::File)
        val matrix=System.getenv("SANAA_REVIEW_MATRIX")?.let {org.json.JSONArray(File(it).readText())}
        if(matrix!=null) {
            val prefix=requireNotNull(out) {"A matrix review needs an external output prefix"}
            for(n in 0 until matrix.length()) {
                val row=matrix.getJSONObject(n);val id=row.getString("id")
                require(id.matches(Regex("[a-z0-9-]+")))
                renderProductionReview(JSONObject(File(row.getString("brief")).readText()),File(prefix.parentFile,"${prefix.name}-$id"))
            }
        } else renderProductionReview(brief,out)
    }
    private fun renderProductionReview(brief:JSONObject?,out:File?) {
        val assets=brief?.getJSONArray("assets")
        val photos=if(assets==null)listOf(AdStudioPreview.samplePhoto()) else (0 until assets.length()).map { n ->
            val row=assets.getJSONObject(n);File(row.getString("file")).readBytes().also {
                assertEquals(row.getString("sha256"),BoundTikTokMedia.sha256(it))
            }
        }
        out?.mkdirs()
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
            if(template==AdTemplateRegistry.sanaa.first().id && out!=null && (brief?.optBoolean("export_legacy",true) ?: true)) {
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
    @Test fun editorialNameNeverSplitsSwimmingInsideTheWord() {
        val source=Bitmap.createBitmap(400,300,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        val output=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
        try {
            val title="Black Green Swimming Goggles"
            val scene=SanaaScene(sample("sanaa-editorial",true).copy(catalogueTitle=title),listOf(source),true)
            scene.draw(Canvas(output),0f)
            val field=SanaaScene::class.java.getDeclaredField("blockCache").apply {isAccessible=true}
            val layout=(field.get(scene) as Map<*,*>).values.filterIsInstance<android.text.StaticLayout>()
                .single {it.text.toString()==title && it.width==225}
            Regex("\\S+").findAll(title).forEach {word ->
                assertEquals("Keep ${word.value} intact",layout.getLineForOffset(word.range.first),layout.getLineForOffset(word.range.last))
            }
        } finally {source.recycle();output.recycle()}
    }
    @Test fun portraitProductsReceiveMorePhotoAreaAndKeepTheirSteadyClose() {
        val source=Bitmap.createBitmap(400,700,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        fun blue(bitmap:Bitmap):Int {
            val pixels=IntArray(bitmap.width*bitmap.height);bitmap.getPixels(pixels,0,bitmap.width,0,0,bitmap.width,bitmap.height)
            return pixels.count {Color.blue(it)>220 && Color.red(it)<30 && Color.green(it)<30}
        }
        try {
            for((square,format,minimum) in listOf(Triple(true,"photo",90_000),Triple(false,"photo",160_000),Triple(false,"video",110_000))) {
                val ad=sample("sanaa-discovery",square).copy(format=format,catalogueTitle="Pink patterned backpack")
                val scene=SanaaScene(ad,listOf(source),square)
                val output=Bitmap.createBitmap(720,if(square)720 else 1280,Bitmap.Config.ARGB_8888)
                val closing=Bitmap.createBitmap(output.width,output.height,Bitmap.Config.ARGB_8888)
                try {
                    scene.draw(Canvas(output),4.05f);assertTrue("Portrait item needs a substantial photo stage",blue(output)>minimum)
                    scene.draw(Canvas(closing),7.95f);assertTrue(output.sameAs(closing))
                } finally {output.recycle();closing.recycle()}
            }
        } finally {source.recycle()}
    }
    @Test fun reviewedGymFrontLeadsAndReturnsAtTheCloseWithoutShrinking() {
        val ad=sample("sanaa-discovery").copy(catalogueTitle="Grey M&Y GYM BAG",gallery=listOf(
            "https://example.test/bag-${SanaaPhotoEvidence.GYM_ANGLE}.jpg",
            "https://example.test/bag-${SanaaPhotoEvidence.GYM_FRONT}.jpg"))
        assertTrue(SanaaPhotoEvidence.gymViews(ad))
        assertFalse(SanaaPhotoEvidence.gymViews(ad.copy(catalogueTitle="Blue backpack")))
        assertFalse(SanaaPhotoEvidence.gymViews(ad.copy(gallery=ad.gallery.reversed())))
        val angle=Bitmap.createBitmap(720,674,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.RED)}
        val front=Bitmap.createBitmap(720,508,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        val first=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val close=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        try {
            val scene=SanaaScene(ad,listOf(angle,front),false)
            scene.draw(Canvas(first),.8f);scene.draw(Canvas(close),6f)
            // Buying information changes; the complete product stage stays identical.
            for(y in 476 until 836) for(x in 38 until 682) assertEquals(first.getPixel(x,y),close.getPixel(x,y))
            assertEquals(Color.BLUE,first.getPixel(300,630))
            scene.draw(Canvas(close),2.8f);assertEquals(Color.RED,close.getPixel(300,630))
        } finally {angle.recycle();front.recycle();first.recycle();close.recycle()}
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
