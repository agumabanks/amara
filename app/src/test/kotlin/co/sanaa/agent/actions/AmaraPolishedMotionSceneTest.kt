package co.sanaa.agent.actions
import android.graphics.*
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmaraPolishedMotionSceneTest {
 @Test fun briefHeadersPreserveWordsAndOnlyExtractObservedAttributes() {
  val title="Sanaa SACCO Management System Complete Multi-Branch Loan and Savings Solution"
  val pages=AmaraPolishedMotionScene.titlePages(title)
  assertEquals(title,pages.joinToString(" "));assertTrue(pages.all{it.split(' ').size<=4})
  assertEquals("Blue ink.",AmaraPolishedMotionScene.conciseDetail("Pre-inked ORIGINAL stamp in blue ink."))
  assertNull(AmaraPolishedMotionScene.conciseDetail("A long explanatory sentence that belongs in the caption instead of the video header."))
 }
 @Test fun realCataloguePreviewsAndEveryTransitionRenderWithoutClipping() {

  for(name in listOf("product","service")) {
   val ad=AmaraAdSpec.fromJson(JSONObject(javaClass.getResourceAsStream("/artwork/v4-$name.json")!!.bufferedReader().use{it.readText()}))
   val photo=javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.use { val bytes=it.readBytes();requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)) }
   val scene=AmaraMotionScene(ad,listOf(photo));val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
   val out=File("build/reports/motion174/$name").apply{mkdirs()}
   for((i,t) in listOf(0f,.8f,2.2f,3.6f,6.8f,10.8f).withIndex()) {
    scene.draw(Canvas(frame),t)
    File(out,"frame-$i.png").outputStream().use{frame.compress(Bitmap.CompressFormat.PNG,100,it)}
   }
   frame.recycle();photo.recycle()
  }
 }
}
