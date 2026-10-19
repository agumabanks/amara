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
class AmaraCampaignMotionSceneTest {
 @Test fun fiveCompositionsRenderRealEvidenceLongTitlesAndOneCommonSignature() {
  val photo=javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.use {
   val b=it.readBytes();BitmapFactory.decodeByteArray(b,0,b.size)!! }
  val closing=mutableListOf<Bitmap>();val openings=mutableListOf<Bitmap>()
  for(design in AmaraDesignSelection.DESIGNS) {
   val name=if(design=="typography")"service" else "product"
   val base=AmaraAdSpec.fromJson(JSONObject(javaClass.getResourceAsStream("/artwork/v5-$name.json")!!.bufferedReader().use{it.readText()}))
   val ad=base.copy(motion=base.motion!!.copy(version=AmaraMotionPlan.CAMPAIGN_VERSION,design=design,placement=if(design=="split")"status" else "tiktok"))
   val scene=AmaraMotionScene(ad,listOf(photo,photo));val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
   val out=File("build/reports/motion176/$design").apply{mkdirs()}
   for((i,t) in listOf(0f,.8f,3.2f,5f,7.7f,9.8f,10.5f,11.5f).withIndex()) {
    scene.draw(Canvas(frame),t)
    File(out,"frame-$i.png").outputStream().use{frame.compress(Bitmap.CompressFormat.PNG,100,it)}
    if(i==0)openings+=frame.copy(Bitmap.Config.ARGB_8888,false)
   }
   closing+=frame.copy(Bitmap.Config.ARGB_8888,false)
   val long=ad.copy(headline="Sanaa SACCO Management System Complete Multi-Branch Loan and Savings Solution",offeringType="SERVICE",
    stampWording="",motion=ad.motion!!.copy(direction="kinetic"))
   for(t in listOf(0f,3.2f,5f,7.7f,10f))AmaraMotionScene(long,listOf(photo)).draw(Canvas(frame),t)
   frame.recycle()
  }
  for(i in openings.indices)for(j in i+1 until openings.size)assertFalse("Designs must differ visibly",openings[i].sameAs(openings[j]))
  assertTrue(closing.all{it.sameAs(closing.first())})
  assertTrue("Resolved wordmark capsule must retain brand-green contrast",Color.green(closing.first().getPixel(326,500))>150)
  (closing+openings).forEach(Bitmap::recycle);photo.recycle()
 }
 @Test fun wordsOnlyNeverDisplaysCoverPhotoAndSignatureResolvesThroughMotion() {
  val a=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
  val b=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)}
  val ad=AmaraAdSpec("Logo Design","From UGX 200,000",null,"Sanaa Media",offeringType="SERVICE",
   motion=AmaraMotionPlan("kinetic","A name. A mark.","From UGX 200,000","Tell us about your business.","price",design="typography"))
  val x=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);val y=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
  for(t in listOf(0f,.8f,3.2f,5f,7.7f,11.5f)) {
   AmaraMotionScene(ad,listOf(a)).draw(Canvas(x),t);AmaraMotionScene(ad,listOf(b)).draw(Canvas(y),t)
   assertTrue(x.sameAs(y))
  }
  SokoSignatureMotion.draw(Canvas(x),.2f);SokoSignatureMotion.draw(Canvas(y),1.8f);assertFalse(x.sameAs(y))
  listOf(a,b,x,y).forEach(Bitmap::recycle)
 }
}
