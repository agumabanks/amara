package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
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
class AmaraSquareReviewTest {
    @Test fun squareComparisonUsesSameOfferAndReadableContactPanel() {
        val source=File("../artifacts/defence-migration-20260909/gallery-0.img").readBytes()
        val photo=BitmapFactory.decodeByteArray(source,0,source.size)
        val out=File("build/reports/square-review-v16").apply { mkdirs() }
        for(theme in 0..1) {
            val ad=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256706272481","Sanaa Media",format="photo",aspect="square",background=theme)
            val before=Bitmap.createBitmap(1080,1080,Bitmap.Config.ARGB_8888)
            val canvas=Canvas(before).apply { scale(1.5f,1.5f) }
            AmaraConversionSceneV10(ad,listOf(photo),true).draw(canvas,0f)
            out.resolve("before-$theme.jpg").outputStream().use { before.compress(Bitmap.CompressFormat.JPEG,94,it) }
            val bytes=AmaraAdRenderer.render(source,ad)
            out.resolve("after-$theme.jpg").writeBytes(bytes)
            val after=BitmapFactory.decodeByteArray(bytes,0,bytes.size)
            assertFalse(before.sameAs(after))
            val chat=Bitmap.createScaledBitmap(after,360,360,true)
            out.resolve("chat-$theme.jpg").outputStream().use { chat.compress(Bitmap.CompressFormat.JPEG,94,it) }
            val changedBytes=AmaraAdRenderer.render(source,ad.copy(whatsapp="+256700000001"))
            val changed=BitmapFactory.decodeByteArray(changedBytes,0,changedBytes.size)
            val contactChanges=(935 until 994 step 2).sumOf { y ->
                (105 until 950 step 2).count { x -> after.getPixel(x,y)!=changed.getPixel(x,y) }
            }
            assertTrue("Contact must be visible in the enquiry panel",contactChanges>100)
            before.recycle();after.recycle();chat.recycle();changed.recycle()
        }
        photo.recycle()
    }
}
