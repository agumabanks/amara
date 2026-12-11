package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.AmaraMotionPlan
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmaraReferencePortraitTest {
    private fun frame(ad:AmaraAdSpec,photo:Bitmap,t:Float):Bitmap =
        Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888).also { AmaraMotionScene(ad,listOf(photo)).draw(Canvas(it),t) }
    private fun changes(a:Bitmap,b:Bitmap,top:Int,bottom:Int)=
        (top until bottom step 2).sumOf { y -> (54 until 598 step 2).count { x -> a.getPixel(x,y)!=b.getPixel(x,y) } }
    private fun plan(design:String)=AmaraMotionPlan("photo-reveal","Take a closer look.","UGX 85,000 / Pc",
        "Confirm availability.","price",design=design)

    @Test fun closingRetainsTheExactOfferPriceAndPhoneAndHasABrandSignature() {
        val photo=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val ad=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256706272481","Sanaa Media",motion=plan("spotlight"))
        for(t in listOf(0f,3f,8.9f,9.4f,10f,11.95f)) {
            val a=frame(ad,photo,t)
            val phone=frame(ad.copy(whatsapp="+256700000001"),photo,t)
            val price=frame(ad.copy(price="UGX 55,000"),photo,t)
            val title=frame(ad.copy(headline="Wax Seal"),photo,t)
            assertTrue("Phone remains legible at $t",changes(a,phone,700,1100)>80)
            assertTrue("Price remains legible at $t",changes(a,price,650,940)>80)
            assertTrue("Offering remains identifiable at $t",changes(a,title,180,310)>80)
            assertTrue("Catalogue image remains on the closing",(320 until 660 step 4).any { y -> a.getPixel(326,y)==Color.RED })
            if(t>=11f)assertEquals(Color.rgb(65,185,153),a.getPixel(60,1020))
            listOf(a,phone,price,title).forEach(Bitmap::recycle)
        }
        val old=ad.copy(motion=ad.motion!!.copy(version=AmaraMotionPlan.SEPTEMBER_CONVERSION_VERSION))
        assertEquals(old.motion,AmaraMotionPlan.fromJson(old.motion!!.toJson()))
        val legacy=frame(old,photo,11f);val current=frame(ad,photo,11f)
        assertFalse("Historical motion retains its earlier layout",legacy.sameAs(current))
        legacy.recycle();current.recycle();photo.recycle()
    }

    @Test fun linkFreeShortUsesTheWebsiteFreeClosingCard() {
        val photo = Bitmap.createBitmap(60, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val ad = AmaraAdSpec("Date Stamp", "UGX 85,000", null, "Example Shop", motion = plan("spotlight"))
        val linked = frame(ad, photo, 14f)
        val short = frame(ad.copy(youtubeLinkFree = true), photo, 14f)
        val expected = Bitmap.createBitmap(720, 1280, Bitmap.Config.ARGB_8888)
        SokoSignatureMotion.draw(Canvas(expected), 2f, showLink = false)

        assertTrue(short.sameAs(expected))
        assertTrue(changes(linked, short, 780, 840) > 0)
        assertEquals(0, changes(linked, short, 450, 770))
        listOf(photo, linked, short, expected).forEach(Bitmap::recycle)
    }

    @Test fun lightProductPhotoSitsOnAFullStageAndStaysLargeInTheClosingBeat() {
        val surface = Color.rgb(248, 245, 243)
        val photo = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(surface) }
        val objectInk = Paint().apply { color = Color.BLACK }
        Canvas(photo).drawRect(35f, 35f, 265f, 265f, objectInk)
        val ad = AmaraAdSpec("Date Stamp", "UGX 85,000", null, "Example Shop", motion = plan("spotlight"))
        val original = frame(ad, photo, 11f)
        val staged = frame(ad.copy(studio = org.json.JSONObject().put(co.sanaa.agent.modules.AdStudioPolicy.PHOTO_STAGE, true)), photo, 11f)
        val testRow = 510

        // The conservative pale-margin trim now enlarges the object into the old
        // x=110 sample. Check the surrounding stage, then the actual object span.
        assertEquals(surface, staged.getPixel(80, testRow))
        assertEquals(surface, staged.getPixel(572, testRow))
        assertNotEquals(surface, original.getPixel(80, testRow))
        assertEquals(Color.BLACK, staged.getPixel(326, testRow))
        assertTrue((54 until 598).count { staged.getPixel(it, testRow) == Color.BLACK } > 380)
        assertTrue((54 until 598).count { staged.getPixel(it, testRow) == Color.BLACK } >
            (54 until 598).count { original.getPixel(it, testRow) == Color.BLACK })
        listOf(photo, original, staged).forEach(Bitmap::recycle)
    }

    @Test fun renderReferenceComparisonAndAllTemplateTypes() {
        val file=File("../artifacts/defence-migration-20260909/gallery-0.img")
        require(file.exists()) { "The retained September comparison photo is required" }
        val photo=BitmapFactory.decodeFile(file.path)!!
        val out=File("build/reports/reference-portrait-v13").apply { mkdirs() }
        val basic=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256706272481","Sanaa Media",format="photo")
        for(style in listOf("editorial","showcase","poster")) {
            for(theme in 0..1) {
                val ad=basic.copy(template=style,background=theme)
                out.resolve("$style-${if(theme==1)"dark" else "light"}.jpg").writeBytes(AmaraAdRenderer.render(file.readBytes(),ad))
            }
        }
        val frames=mutableListOf<Bitmap>()
        for(design in listOf("orbit","spotlight","gallery","split","typography")) {
            val ad=basic.copy(format="video",background=1,motion=plan(design).let {
                if(design=="typography")it.copy(direction="kinetic") else it
            })
            val dir=out.resolve(design).apply { mkdirs() }
            dir.resolve("brief.json").writeText(ad.toJson().toString(2))
            for((name,t) in listOf("opening" to 0f,"middle" to 5f,"closing" to 11f)) {
                val b=frame(ad,photo,t)
                dir.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
                if(name=="opening")frames+=b else b.recycle()
            }
        }
        for(i in frames.indices)for(j in i+1 until frames.size)assertFalse("Design choices must change the composition",frames[i].sameAs(frames[j]))
        frames.forEach(Bitmap::recycle)
        // Review videos use production scene frames at the encoder's actual 24 fps.
        for((style,design) in listOf("showcase" to "spotlight","editorial" to "gallery","poster" to "split")) {
            val ad=basic.copy(format="video",template=style,background=if(style=="showcase")1 else 0,motion=plan(design))
            val dir=out.resolve("video-$style").apply { mkdirs() }
            for(i in 0 until 288) {
                val b=frame(ad,photo,i/24f)
                dir.resolve("%03d.png".format(i)).outputStream().use { b.compress(Bitmap.CompressFormat.PNG,100,it) }
                b.recycle()
            }
        }
        photo.recycle()
    }
}
