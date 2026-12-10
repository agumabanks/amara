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
class AmaraBrandedMotionSceneTest {
 @Test fun bothTreatmentsHaveTheSameSokoClosingAndMovingBackground() {
  val photo=Bitmap.createBitmap(300,300,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
  val frames=mutableListOf<Bitmap>()
  for(direction in listOf("photo-reveal","kinetic")) {
   val ad=AmaraAdSpec("Logo Design","From UGX 200,000",null,"Sanaa Media",offeringType="SERVICE",
    motion=AmaraMotionPlan(direction,"Short hook.","From UGX 200,000","Tell us about your business.","price",AmaraMotionPlan.BRANDED_VERSION))
   val scene=AmaraMotionScene(ad,listOf(photo));val a=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
   val b=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
   scene.draw(Canvas(a),.2f);scene.draw(Canvas(b),1.2f)
   assertTrue((500 until 1100 step 4).any{y -> (610 until 720 step 4).any{x -> a.getPixel(x,y)!=b.getPixel(x,y)}})
   scene.draw(Canvas(a),11.5f);frames+=a;b.recycle()
  }
  assertTrue(frames[0].sameAs(frames[1]))
  frames.forEach(Bitmap::recycle);photo.recycle()
 }
 @Test fun realCataloguePreviewAndLongTitleFrames() {
  val photo=javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.use {
   val bytes=it.readBytes();requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)) }
  for(name in listOf("product","service")) {
   val ad=AmaraAdSpec.fromJson(JSONObject(javaClass.getResourceAsStream("/artwork/v5-$name.json")!!.bufferedReader().use{it.readText()}))
   val scene=AmaraMotionScene(ad,listOf(photo));val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
   val out=File("build/reports/motion175/$name").apply{mkdirs()}
   for((i,t) in listOf(0f,.8f,2.2f,3.6f,6.8f,8.8f,10.2f,11.5f).withIndex()) {
    scene.draw(Canvas(frame),t)
    File(out,"frame-$i.png").outputStream().use{frame.compress(Bitmap.CompressFormat.PNG,100,it)}
   }
   frame.recycle()
  }
  val long=AmaraAdSpec("Sanaa SACCO Management System Complete Multi-Branch Loan and Savings Solution","Ask for a quote",null,"Sanaa Media",
   offeringType="SERVICE",motion=AmaraMotionPlan("kinetic","Short hook.","Ask for a quote","Share your brief.","price"))
  val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
  for(t in listOf(0f,2.2f,3.5f,5.2f,8f,10f))AmaraMotionScene(long,listOf(photo)).draw(Canvas(frame),t)
  frame.recycle();photo.recycle()
 }
}
