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

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AmaraOfferingMotionSceneTest {
 private fun captured()=AmaraAdSpec.fromJson(JSONObject(javaClass.getResourceAsStream("/artwork/v6-chef-coats.json")!!.bufferedReader().use{it.readText()}))
 @Test fun newTangibleServicesShowExamplesBeforeThreeSecondsWhileV6ReplayPreservesWordsOnly() {
  val red=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
  val blue=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)}
  val x=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);val y=x.copy(Bitmap.Config.ARGB_8888,true)
  val old=captured();val fresh=old.copy(motion=old.motion!!.copy(version=AmaraMotionPlan.VERSION,direction="photo-reveal"))
  for(t in listOf(0f,.8f,2.8f,3.2f,5f)) {
   AmaraMotionScene(old,listOf(red)).draw(Canvas(x),t);AmaraMotionScene(old,listOf(blue)).draw(Canvas(y),t);assertTrue(x.sameAs(y))
   AmaraMotionScene(fresh,listOf(red)).draw(Canvas(x),t);AmaraMotionScene(fresh,listOf(blue)).draw(Canvas(y),t);assertFalse(x.sameAs(y))
  }
  for(t in listOf(7.7f,11.5f)) {
   AmaraMotionScene(old,listOf(red)).draw(Canvas(x),t);AmaraMotionScene(fresh,listOf(red)).draw(Canvas(y),t)
   assertTrue("Offer and signature stay consistent",x.sameAs(y))
  }
  listOf(red,blue,x,y).forEach(Bitmap::recycle)
 }
 @Test fun unverifiedAbstractServiceCoverNeverAppearsInAnyNewDesign() {
  val a=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
  val b=Bitmap.createBitmap(320,320,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)}
  val x=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888);val y=x.copy(Bitmap.Config.ARGB_8888,true)
  for(design in AmaraDesignSelection.DESIGNS) {
   val ad=captured().copy(headline="Logo Design for Chef Coats",motion=captured().motion!!.copy(version=AmaraMotionPlan.VERSION,direction="kinetic",design=design))
   for(t in listOf(0f,2f,3.2f,5f)) {
    AmaraMotionScene(ad,listOf(a)).draw(Canvas(x),t);AmaraMotionScene(ad,listOf(b)).draw(Canvas(y),t);assertTrue(x.sameAs(y))
   }
  }
  listOf(a,b,x,y).forEach(Bitmap::recycle)
 }
}
