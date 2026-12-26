package co.sanaa.agent.actions

import android.graphics.*
import co.sanaa.agent.modules.AmaraAdSpec
import co.sanaa.agent.modules.SquareAdRotation
import java.io.File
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
class WhatsAppProductVisibilityTest {
    @Test fun longOfferingNamesUseAFullWidthHeadingAndKeepPortraitPhotosComplete() {
        val photo=Bitmap.createBitmap(200,600,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        try {
            for(design in SquareAdRotation.DESIGNS)for(theme in 0..1) {
                val ad=AmaraAdSpec("Sanaa SACCO Management System Complete Multi-Branch Loan and Savings Solution",
                    "From UGX 200,000",null,"Example shop",template=design,background=theme,format="photo",aspect="square",
                    attentionHook="Keep your records together.")
                val result=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
                try {
                    AmaraSquareScene(ad,photo).draw(Canvas(result))
                    var left=720;var top=720;var right=-1;var bottom=-1
                    for(y in 0 until 590)for(x in 0 until 720)if(result.getPixel(x,y)==Color.BLUE) {
                        left=minOf(left,x);right=maxOf(right,x);top=minOf(top,y);bottom=maxOf(bottom,y)
                    }
                    assertTrue("Long copy leaves a useful complete photo in $design/$theme",bottom-top>=260)
                    assertEquals(3f,(bottom-top+1).toFloat()/(right-left+1),.04f)
                    assertTrue("Photo leaves the ordering panel clear",bottom<590)
                } finally {result.recycle()}
            }
        } finally {photo.recycle()}
    }

    @Test fun tallCardsKeepTheCompleteLocalAmountTogetherAndRetainItsQualifierAndUnit() {
        val photo=Bitmap.createBitmap(200,600,Bitmap.Config.ARGB_8888)
        try {
            for(price in listOf("From 1,000,000/= per piece","UGX 85,000 / Pc","250,000/=")) {
                val ad=AmaraAdSpec("Pencil case",price,"+256700000001","Example shop",
                    template="square-calm",format="photo",aspect="square")
                val lines=AmaraSquareScene(ad,photo).tallPriceLayouts()
                val parts=co.sanaa.agent.modules.AdPriceDisplay.parts(co.sanaa.agent.modules.AdPriceDisplay.format(price))
                val amount=lines.single {it.text.toString()==parts.amount}
                assertEquals("The amount and /= stay together",1,amount.lineCount)
                assertEquals(listOf(parts.qualifier,parts.amount,parts.unit).filter(String::isNotBlank),lines.map {it.text.toString()})
                assertTrue(AmaraSquareScene(ad.copy(studio=JSONObject().put("showPrice",false)),photo).tallPriceLayouts().isEmpty())
            }
        } finally {photo.recycle()}
    }

    @Test fun wideSquareAndTallProductsStayLargeCompleteAndUndistortedInEveryClassicDesign() {
        for((w,h) in listOf(600 to 400,400 to 400,400 to 500,300 to 400,200 to 600)) {
            val source=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
            val markers=listOf(Color.RED,Color.GREEN,Color.YELLOW,Color.MAGENTA)
            listOf(0 to 0,w-20 to 0,0 to h-20,w-20 to h-20).forEachIndexed {i,(x,y) ->
                Canvas(source).drawRect(x.toFloat(),y.toFloat(),x+20f,y+20f,Paint().apply {color=markers[i]})
            }
            try {
                for(design in SquareAdRotation.DESIGNS)for(theme in 0..1) {
                    val ad=AmaraAdSpec("Pencil case","25,000/= per piece","+256700000001","Example shop",
                        template=design,background=theme,format="photo",aspect="square")
                    val result=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
                    try {
                        AmaraSquareScene(ad,source).draw(Canvas(result))
                        var left=720;var top=720;var right=-1;var bottom=-1
                        val markerCounts=IntArray(4)
                        for(y in 0 until 590)for(x in 0 until 720) {
                            val pixel=result.getPixel(x,y)
                            if(pixel==Color.BLUE) {left=minOf(left,x);top=minOf(top,y);right=maxOf(right,x);bottom=maxOf(bottom,y)}
                            markers.forEachIndexed {i,color ->if(pixel==color)markerCounts[i]++}
                        }
                        val width=right-left+1;val height=bottom-top+1
                        val label="$design/$theme source=$w×$h result=$width×$height"
                        if(w>h)assertTrue(label,width>=590 && height>=390)
                        else if(w==h)assertTrue(label,width>=390 && height>=390)
                        else assertTrue(label,height>=490)
                        assertEquals("Preserve product proportions: $label",w.toFloat()/h,width.toFloat()/height,.015f)
                        assertTrue("Every source corner remains visible: $label",markerCounts.all {it>5})
                        assertTrue("Photo leaves the ordering panel clear: $label",bottom<590)
                    } finally {result.recycle()}
                }
            } finally {source.recycle()}
        }
    }

    @Test fun completeNamesAndHooksFitWithLongBrandsAndQualifiedPrices() {
        val source=Bitmap.createBitmap(200,600,Bitmap.Config.ARGB_8888).apply {eraseColor(Color.BLUE)}
        try {
            for(tall in listOf(true,false))for(design in SquareAdRotation.DESIGNS)for(longBrand in listOf(true,false)) {
                val photo=if(tall)source else Bitmap.createScaledBitmap(source,600,400,false)
                val ad=AmaraAdSpec("Personalised Conference Notebooks","From 1,000,000/= per piece","+256700000001",
                    if(longBrand)"Professional Corporate Gifts and Conference Supplies Kampala" else "Example shop",
                    template=design,format="photo",aspect="square",attentionHook="Make every meeting memorable with your own personal touch.")
                val result=Bitmap.createBitmap(720,720,Bitmap.Config.ARGB_8888)
                try {
                    AmaraSquareScene(ad,photo).draw(Canvas(result))
                    System.getenv("WHATSAPP_PHOTO_REVIEW")?.let {path ->
                        val out=File(JSONObject(File(path).readText()).getString("output")).apply {mkdirs()}
                        out.resolve("edge-$design-$tall-$longBrand.jpg").outputStream().use {result.compress(Bitmap.CompressFormat.JPEG,94,it)}
                    }
                }
                finally {result.recycle();if(photo!==source)photo.recycle()}
            }
        } finally {source.recycle()}
    }

    @Test fun optionalExternalCatalogueReviewRendersExactSavedFactsAndVerifiedSources() {
        val path=System.getenv("WHATSAPP_PHOTO_REVIEW") ?: return
        val review=JSONObject(File(path).readText())
        val out=File(review.getString("output")).apply {mkdirs()}
        require(out.isAbsolute && !out.canonicalFile.toPath().startsWith(File("..").canonicalFile.toPath()))
        val rows=review.getJSONArray("items")
        for(i in 0 until rows.length()) {
            val row=rows.getJSONObject(i)
            val bytes=File(row.getString("source")).readBytes()
            assertEquals(row.getString("sha256"),BoundTikTokMedia.sha256(bytes))
            val ad=AmaraAdSpec.fromJson(row.getJSONObject("ad"))
            out.resolve("saved-spec-$i.jpg").writeBytes(AmaraAdRenderer.render(bytes,ad))
            for(design in SquareAdRotation.DESIGNS)for(theme in 0..1) {
                out.resolve("product-$i-$design-$theme.jpg").writeBytes(AmaraAdRenderer.render(bytes,ad.copy(template=design,background=theme)))
            }
        }
    }
}
