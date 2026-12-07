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
}
