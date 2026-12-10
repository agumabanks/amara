package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.SquareAdRotation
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
class AmaraSquareCollectionTest {
    @Test fun renderTenDistinctDesignsAndCheckContactAtChatSize() {
        val bytes=File("../artifacts/defence-migration-20260909/gallery-0.img").readBytes()
        val out=File("build/reports/square-collection-v17").apply { mkdirs() }
        val sheet=Bitmap.createBitmap(1800,800,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(sheet);canvas.drawColor(Color.rgb(229,232,230))
        val results=mutableListOf<Bitmap>()
        for((i,design) in SquareAdRotation.DESIGNS.withIndex()) for(theme in 0..1) {
            val ad=AmaraAdSpec("Date Stamp","UGX 85,000 / Pc","+256706272481","Sanaa Media",template=design,background=theme,format="photo",aspect="square")
            val encoded=AmaraAdRenderer.render(bytes,ad)
            val result=BitmapFactory.decodeByteArray(encoded,0,encoded.size);results+=result
            out.resolve("$design-${if(theme==1)"dark" else "light"}.jpg").writeBytes(encoded)
            val chat=Bitmap.createScaledBitmap(result,360,360,true)
            out.resolve("$design-${if(theme==1)"dark" else "light"}-chat.jpg").outputStream().use { chat.compress(Bitmap.CompressFormat.JPEG,94,it) }
            canvas.drawBitmap(chat,i*360f,theme*400f,null)
            val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.rgb(12,28,31);textSize=21f }
            canvas.drawText("${design.removePrefix("square-").replaceFirstChar(Char::titlecase)} · ${if(theme==1)"Dark" else "Light"}",i*360f+16,theme*400f+387,p)
            val changedBytes=AmaraAdRenderer.render(bytes,ad.copy(whatsapp="+256700000001"))
            val changed=BitmapFactory.decodeByteArray(changedBytes,0,changedBytes.size)
            val diff=(935 until 995 step 3).sumOf { y->(105 until 960 step 3).count { x->result.getPixel(x,y)!=changed.getPixel(x,y) } }
            assertTrue("Contact visible in $design/$theme",diff>60)
            assertEquals(1080,result.width);assertEquals(1080,result.height)
            chat.recycle();changed.recycle()
        }
        for(i in results.indices)for(j in i+1 until results.size)assertFalse("Each design/theme is distinct",results[i].sameAs(results[j]))
        out.resolve("collection.jpg").outputStream().use { sheet.compress(Bitmap.CompressFormat.JPEG,95,it) }
        results.forEach(Bitmap::recycle);sheet.recycle()
    }
}
