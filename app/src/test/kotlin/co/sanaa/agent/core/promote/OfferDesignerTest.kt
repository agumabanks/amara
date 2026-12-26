package co.sanaa.agent.core.promote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.content.FileProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfferDesignerTest {
    @Test fun allTwentyDesignsProduceDifferentPortraitsAndPlaceTheHeroInsideTheMovieViewport() {
        val context = RuntimeEnvironment.getApplication()
        val authority = "${context.packageName}.files"
        FileProvider().attachInfo(context, context.packageManager.resolveContentProvider(authority,
            android.content.pm.PackageManager.GET_META_DATA)!!)
        val directory = File(context.cacheDir,"agent-creatives").apply { mkdirs() }
        val file = File(directory,"test-creative.png")
        val media = Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888)
        media.eraseColor(Color.BLUE)
        file.outputStream().use { media.compress(Bitmap.CompressFormat.PNG,100,it) }
        media.recycle()
        val uri = FileProvider.getUriForFile(context,authority,file).toString()
        val recipe = mapOf("sources" to listOf(uri,uri),"logo" to uri, "align" to "center",
            "price" to "UGX 45000","title" to "Handmade bags","description" to "Woven cotton")
        val hashes = (0..19).map { design ->
            val renderer = OfferDesigner(context, recipe + ("design" to design))
            val bytes = renderer.render()
            System.getenv("AMARA_DESIGN_PREVIEW_DIR")?.let { output ->
                File(output).mkdirs()
                File(output, "design-$design.jpg").writeBytes(bytes)
            }
            val image = BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            assertEquals(720,image.width)
            assertEquals(1280,image.height)
            assertTrue(Color.blue(image.getPixel(360,renderer.movieY + 270)) > 240)
            image.recycle()
            bytes.contentHashCode()
        }
        assertEquals(20,hashes.distinct().size)
    }
    @Test fun composedLayoutsMatchTheServerContractAndRenderAllRatios() {
        val contract=org.json.JSONObject(javaClass.classLoader!!.getResourceAsStream("promote-layouts.json")!!.bufferedReader().readText())
        val context=RuntimeEnvironment.getApplication()
        val authority="${context.packageName}.files"
        FileProvider().attachInfo(context,context.packageManager.resolveContentProvider(authority,android.content.pm.PackageManager.GET_META_DATA)!!)
        val directory=File(context.cacheDir,"agent-creatives").apply {mkdirs()}
        val file=File(directory,"composed.png")
        val original=System.getenv("AMARA_OFFER_PREVIEW_SOURCE")
        if(original!=null) File(original).copyTo(file,overwrite=true) else {
            val bitmap=Bitmap.createBitmap(80,120,Bitmap.Config.ARGB_8888);bitmap.eraseColor(Color.BLUE)
            file.outputStream().use {bitmap.compress(Bitmap.CompressFormat.PNG,100,it)};bitmap.recycle()
        }
        val uri=FileProvider.getUriForFile(context,authority,file).toString()
        val logo=System.getenv("AMARA_OFFER_PREVIEW_LOGO")?.let { path ->
            val target=File(directory,"brand.jpg");File(path).copyTo(target,overwrite=true);FileProvider.getUriForFile(context,authority,target).toString()
        }
        val recipe=mapOf("layoutVersion" to 2,"sources" to listOf(uri),"brand" to if(logo==null)"SKOOLIES" else "", "logo" to logo,
            "title" to "Find your next pair", "price" to "UGX 45,000", "description" to "A closer look at your next favourite pair.","cta" to "Ask for details", "align" to "left")
        for(aspect in listOf("portrait","feed","square","landscape")) {
            val hashes=(0..19).map { index ->
                val layout=OfferLayout.create(aspect,index%5);val expected=contract.getJSONArray(aspect).getJSONArray(index%5)
                assertEquals(expected.getInt(0),layout.width);assertEquals(expected.getInt(1),layout.height)
                val rect=expected.getJSONArray(2)
                assertEquals((0..3).map(rect::getInt),listOf(layout.hero.x,layout.hero.y,layout.hero.w,layout.hero.h))
                for(b in listOfNotNull(layout.hero,layout.copy,layout.footer)) {
                    assertTrue(b.w>0 && b.h>0 && b.x>=0 && b.y>=0 && b.x+b.w<=layout.width && b.y+b.h<=layout.height)
                }
                if(aspect=="portrait") for(b in listOfNotNull(layout.copy,layout.footer))
                    assertTrue("Essential portrait content must stay inside the social safe area",b.x>=48 && b.x+b.w<=672 && b.y>=180 && b.y+b.h<=832)
                fun overlaps(a:OfferBox,b:OfferBox)=a.x<b.x+b.w && b.x<a.x+a.w && a.y<b.y+b.h && b.y<a.y+a.h
                assertFalse(overlaps(layout.hero,layout.copy));layout.footer?.let {assertFalse(overlaps(layout.hero,it))}
                val bytes=OfferDesigner(context,recipe+mapOf("aspect" to aspect,"design" to index)).render()
                val image=BitmapFactory.decodeByteArray(bytes,0,bytes.size)
                assertEquals(layout.width*3/2,image.width);assertEquals(layout.height*3/2,image.height);image.recycle()
                System.getenv("AMARA_DESIGN_PREVIEW_DIR")?.let {out ->File(out).mkdirs();File(out,"$aspect-$index.jpg").writeBytes(bytes)}
                bytes.contentHashCode()
            }
            assertEquals(20,hashes.distinct().size)
        }
    }

    @Test fun motionLayersKeepPhotoInsetAndSaleStickerAbovePrimaryVideo() {
        val context = RuntimeEnvironment.getApplication()
        val authority = "${context.packageName}.files"
        FileProvider().attachInfo(context, context.packageManager.resolveContentProvider(authority,
            android.content.pm.PackageManager.GET_META_DATA)!!)
        val directory = File(context.cacheDir, "agent-creatives").apply { mkdirs() }
        fun solid(name: String, color: Int): String {
            val file = File(directory, "$name.png")
            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            return FileProvider.getUriForFile(context, authority, file).toString()
        }
        val sources = listOf(solid("primary", Color.BLUE), solid("detail", Color.RED))
        val recipe = mapOf("sources" to sources, "layoutVersion" to 3, "aspect" to "square",
            "design" to 0, "title" to "Canvas shoes", "sticker" to "Members only",
            "arrangement" to "pip", "media" to sources.map { mapOf("uri" to it, "fit" to "cover") })
        val designer = OfferDesigner(context, recipe)
        val overlayBytes = designer.renderMotionOverlay()
        val overlay = BitmapFactory.decodeByteArray(overlayBytes, 0, overlayBytes.size)
        val baseBytes = designer.renderMotionBase()
        val base = BitmapFactory.decodeByteArray(baseBytes, 0, baseBytes.size)
        try {
            val inset = OfferStudioGeometry.boxes(OfferLayout.create("square", 0).hero, "pip", 2)[1]
            val x = (inset.x + inset.w / 2) * 3 / 2
            val y = (inset.y + inset.h / 2) * 3 / 2
            assertEquals(Color.RED, overlay.getPixel(x, y))
            assertTrue(Color.blue(base.getPixel(x, y)) > 240)
            assertEquals(0, Color.alpha(overlay.getPixel(270, 230)))
            assertEquals(255, Color.alpha(overlay.getPixel(45, 50)))
        } finally {
            overlay.recycle()
            base.recycle()
        }
    }

}
