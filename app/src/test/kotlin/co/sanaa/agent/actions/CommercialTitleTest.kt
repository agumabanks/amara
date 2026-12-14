package co.sanaa.agent.actions

import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CommercialTitleTest {
    @Test fun twoLinesAcrossPlacements() {
        for(width in listOf(225,418,544,624)) for(text in listOf("Black Green Swimming Goggles", "Back to school", "Thermal\nMini\nPrinter",
            "Spot UV Business Cards - Raised Gloss Effect (350gsm)",
            "School Branding Pack for printing uniforms stationery and display items")) {
            val layout=CommercialTitle.fit(text,width,128,74f,18f,Color.BLACK)
            assertTrue(layout.lineCount in 1..2)
            assertTrue(layout.paint.typeface.weight in 800..900)
            assertTrue(layout.height<=128)
            for(i in 0 until layout.lineCount) assertTrue(layout.getLineWidth(i)<=width)
        }
    }
    @Test fun refusesImpossibleCodesWithoutTruncation() {
        assertTrue(runCatching { CommercialTitle.fit("X".repeat(150),320,115,52f,23f,Color.BLACK) }.isFailure)
    }
    @Test fun preservesNormalNames() {
        val goggles="Black Green Swimming Goggles"
        assertEquals(goggles,CommercialTitle.fit(goggles,225,286,58f,18f,Color.BLACK).text.toString())
        assertEquals("Gym Bag",CommercialTitle.fit("Gym   Bag",544,128,62f,24f,Color.BLACK).text.toString())
    }
}
