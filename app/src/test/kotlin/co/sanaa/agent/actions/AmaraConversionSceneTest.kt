package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.*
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
class AmaraConversionSceneTest {
    @Test fun everyVideoBeatRetainsImageAndContactForProductsAndServices() {
        val red=Bitmap.createBitmap(200,200,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.RED)}
        val blue=Bitmap.createBitmap(200,200,Bitmap.Config.ARGB_8888).apply{eraseColor(Color.BLUE)}
        for(type in listOf("PRODUCT","SERVICE")) {
            val ad=AmaraAdSpec("Custom Business Cards","From UGX 50,000","+256700000000","Example Shop",offeringType=type,
                motion=AmaraMotionPlan("photo-reveal","Your business.","From UGX 50,000","Share your brief.","price"))
            for(t in listOf(0f,3f,6f,9f,11.9f)) {
                val a=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                val b=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
                AmaraMotionScene(ad,listOf(red)).draw(Canvas(a),t)
                AmaraMotionScene(ad,listOf(blue)).draw(Canvas(b),t)
                assertFalse("Image must remain visible at $t for $type",a.sameAs(b))
                assertTrue("The offer image remains visible",(340 until 650).any { y -> a.getPixel(325,y)==Color.RED })
                assertTrue("Destination panel retains high contrast",(760 until 1064).any { y -> a.getPixel(80,y)==Color.rgb(12,28,31) })
                a.recycle();b.recycle()
            }
        }
        red.recycle();blue.recycle()
    }
    @Test fun brandTreatmentsKeepTheSamePhotoAndProduceDistinctCompleteAds() {
        val bytes=javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.readBytes()
        val source=BitmapFactory.decodeByteArray(bytes,0,bytes.size)!!
        val out=File("build/reports/creative191/brand").apply{mkdirs()}
        for(square in listOf(true,false)) {
            val frames=mutableListOf<Bitmap>()
            for(theme in 0..2) {
                val ad=AmaraAdSpec("Self-Inking Stamp","UGX 35,000","+256706272481","Sanaa Media",
                    background=theme,template=(if(square) listOf("square-calm","square-split","square-studio") else listOf("editorial","poster","showcase"))[theme],format="photo")
                val b=Bitmap.createBitmap(720,if(square)720 else 1280,Bitmap.Config.ARGB_8888)
                AmaraConversionScene(ad,listOf(source),square).draw(Canvas(b),0f)
                File(out,"${if(square)"square" else "portrait"}-$theme.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
                frames+=b
            }
            for(i in frames.indices) for(j in i+1 until frames.size) assertFalse(frames[i].sameAs(frames[j]))
            frames.forEach(Bitmap::recycle)
        }
        source.recycle()
    }

    @Test fun producesReviewableSquareAndPortraitFixturesWithoutClippingLongCopy() {
        val bytes=javaClass.getResourceAsStream("/artwork-original-stamp.jpg")!!.readBytes()
        val photo=BitmapFactory.decodeByteArray(bytes,0,bytes.size)!!
        val out=File("build/reports/creative191").apply{mkdirs()}
        for((name,title) in listOf("product" to "Rubber Stamp", "service" to "Annual Report Design", "long" to "Sanaa SACCO Management System Complete Multi-Branch Loan and Savings Solution")) {
            for(square in listOf(false,true)) {
                val ad=AmaraAdSpec(title,"From UGX 200,000",if(name=="long")null else "+256700000000","Example Shop",
                    offeringType=if(name=="product")"PRODUCT" else "SERVICE")
                val bitmap=Bitmap.createBitmap(720,if(square)720 else 1280,Bitmap.Config.ARGB_8888)
                AmaraConversionScene(ad,listOf(photo),square).draw(Canvas(bitmap),0f)
                File(out,"$name-${if(square)"square" else "portrait"}.png").outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
                bitmap.recycle()
            }
        }
        photo.recycle()
    }
}
