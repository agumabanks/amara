package co.sanaa.agent.actions
import android.graphics.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CataloguePhotoBoundsTest {
    @Test fun whatsAppFlatGreyMarginKeepsWhiteGoodsAndFaintPrint() {
        val photo=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.rgb(240,240,240))}
        val c=Canvas(photo);val p=Paint().apply {color=Color.WHITE}
        c.drawRect(180f,150f,420f,430f,p)
        p.color=Color.rgb(239,240,240);c.drawRect(100f,470f,300f,480f,p)
        val bounds=CataloguePhotoBounds.whatsAppContent(photo)
        assertTrue(bounds.width()<500 && bounds.height()<500)
        for(y in 0 until 600)for(x in 0 until 600)if(photo.getPixel(x,y)!=Color.rgb(240,240,240))assertTrue(bounds.contains(x,y))
        assertEquals("Other channels keep their existing margin policy",Rect(0,0,600,600),CataloguePhotoBounds.content(photo))
        photo.setPixel(0,300,Color.rgb(239,240,240))
        assertEquals("Even faint edge detail prevents trimming",Rect(0,0,600,600),CataloguePhotoBounds.whatsAppContent(photo))
        photo.recycle()
    }

    @Test fun whatsAppContextualAndEmptyPhotographsRetainTheirCompleteBounds() {
        val photo=Bitmap.createBitmap(200,100,Bitmap.Config.ARGB_8888)
        for(color in listOf(Color.BLUE,Color.rgb(240,240,240),Color.TRANSPARENT)) {
            photo.eraseColor(color)
            assertEquals(Rect(0,0,200,100),CataloguePhotoBounds.whatsAppContent(photo))
        }
        photo.recycle()
    }

    @Test fun whiteMarginsShrinkButProductEdgesAndSeparatePrintedMarksRemain() {
        val photo=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val c=Canvas(photo);val p=Paint().apply { color=Color.RED };c.drawRect(200f,100f,400f,400f,p)
        p.color=Color.BLUE;c.drawRect(260f,450f,330f,480f,p)
        val bounds=CataloguePhotoBounds.content(photo)
        assertTrue(bounds.width()<500 && bounds.height()<500)
        for(y in 0 until 600)for(x in 0 until 600)if(photo.getPixel(x,y)!=Color.WHITE)assertTrue(bounds.contains(x,y))
        photo.recycle()
    }
    @Test fun edgeContentPreventsTrimmingAndPreservesWideAndTallPhotographs() {
        for(size in listOf(600 to 300,300 to 600)) {
            val photo=Bitmap.createBitmap(size.first,size.second,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            assertEquals(Rect(0,0,size.first,size.second),CataloguePhotoBounds.content(photo));photo.recycle()
        }
    }
    @Test fun faintGreyDetailsAreNotMistakenForEmptyWhiteOrACorruptCrop() {
        val photo=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        assertEquals(Rect(0,0,600,600),CataloguePhotoBounds.content(photo))
        val p=Paint().apply { color=Color.rgb(240,240,240) };Canvas(photo).drawRect(40f,40f,560f,560f,p)
        val bounds=CataloguePhotoBounds.content(photo)
        assertTrue(bounds.contains(40,40));assertTrue(bounds.contains(559,559));photo.recycle()
    }

    @Test fun lightStageMatchesNeutralEdgesAndLeavesPhotosWithColourAlone() {
        val photo = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        assertEquals(Color.WHITE, CataloguePhotoBounds.lightStageColor(photo))
        val warmWhite = Color.rgb(248, 245, 243)
        photo.eraseColor(warmWhite)
        assertEquals(warmWhite, CataloguePhotoBounds.lightStageColor(photo))
        photo.setPixel(0, 0, Color.BLUE)
        assertNull(CataloguePhotoBounds.lightStageColor(photo))
        photo.recycle()
    }
}
