package co.sanaa.agent.actions

import android.graphics.*
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.ProductAdTemplate
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KineticFocusTest {
    @Before fun initFonts() = SanaaFonts.initialize(ApplicationProvider.getApplicationContext())

    @Test fun syntheticDeviceReviewCoversAllPlacementsAndTitleCases() {
        assertEquals(12,KineticReview.render().length())
    }

    @Test fun offerAndTitleClearTheHeroInBothThemesAndWithoutAPrice() {
        for(channel in listOf("tiktok","status","youtube","groups")) {
            for(theme in listOf("light","dark")) for(price in listOf("From 1,600,000/=","")) {
                val style=ProductAdTemplate.KINETIC
                val square=channel=="groups"
                val title="Professional Company Flag\nDesign & Printing Services"
                val sample=AdStudioPreview.sampleArtwork(channel,style.id)
                val ad=sample.copy(headline=title,price=price,whatsapp=if(channel=="youtube") null else "+256700000000",
                    studio=sample.studio!!.put("theme",theme).put("showPrice",price.isNotEmpty()))
                val light=StudioLight(style,square,theme,Color.BLUE,true,ProductAdTemplate.focus(ad))
                val layout=StudioLayout(ad,style,square,light)
                assertEquals(title,ad.headline)
                assertEquals("Company Flag Design & Printing Services",layout.title.text.toString())
                assertEquals(900,layout.title.paint.typeface.weight)
                assertTrue(layout.title.lineCount<=2)
                assertTrue(layout.blocks.values.none { RectF.intersects(it,layout.image) })
                assertEquals(price.isNotEmpty(),"price" in layout.blocks)
                assertTrue(StudioLight.contrast(light.accent,light.paper)>=4.5)
                if(channel=="tiktok")assertTrue(layout.blocks.getValue("headline").top>=160f)
            }
        }
    }

    @Test fun unbrokenModelSurvivesAndImpossibleCopyCannotBeClipped() {
        val code="StudioHeadphonesReferenceS324Black"
        val fit=CommercialTitle.fit(code,540,138,64f,23f,Color.BLACK,focus=true)
        assertEquals(code,fit.text.toString())
        assertEquals(2,fit.lineCount)
        assertThrows(IllegalArgumentException::class.java) {
            CommercialTitle.fit("W".repeat(220),540,138,64f,23f,Color.BLACK,focus=true)
        }
    }
}
