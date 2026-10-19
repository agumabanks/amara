package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.Canvas
import co.sanaa.agent.modules.AmaraAdSpec

/** Current artwork dispatcher. Historical v10 motion retains its own renderer. */
internal class AmaraConversionScene(ad:AmaraAdSpec,photos:List<Bitmap>,square:Boolean=false) {
    private val portrait=if(!square)AmaraReferencePortrait(ad,photos) else null
    private val compact=if(square)AmaraSquareScene(ad,photos.first()) else null
    fun draw(canvas:Canvas,seconds:Float) {
        portrait?.draw(canvas,seconds)
        compact?.draw(canvas)
    }
}
