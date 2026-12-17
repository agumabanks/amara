package co.sanaa.agent.actions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import co.sanaa.agent.modules.ProductAdTemplate
import org.json.JSONArray
import org.json.JSONObject

/** Device font and layout check. Only synthetic Studio samples are rendered, entirely in memory. */
internal object KineticReview {
    fun render():JSONArray {
        val photo=AdStudioPreview.samplePhoto()
        val source=requireNotNull(BitmapFactory.decodeByteArray(photo,0,photo.size))
        val frame=Bitmap.createBitmap(720,1280,Bitmap.Config.ARGB_8888)
        val results=JSONArray()
        try {
            for(channel in listOf("groups","status","tiktok","youtube")) {
                val sample=AdStudioPreview.sampleArtwork(channel,ProductAdTemplate.KINETIC.id)
                check(ProductAdTemplate.focus(sample))
                for(name in listOf("Professional Over-Ear Studio Headphones with Detachable Cable S324",
                    "Studio\nHeadphones\nS324","StudioHeadphonesReferenceS324Black")) {
                    val scene=StudioCampaign(sample.copy(headline=name),listOf(source),ProductAdTemplate.KINETIC,channel=="groups")
                    val title=scene.layout.title
                    val weight=if(android.os.Build.VERSION.SDK_INT>=28) title.paint.typeface.weight else null
                    check(weight==null || weight==900)
                    check(title.lineCount in 1..2 && (0 until title.lineCount).all {
                        title.getLineWidth(it)<=title.width && title.getEllipsisCount(it)==0
                    })
                    scene.draw(Canvas(frame),0f)
                    if(channel!="groups") scene.draw(Canvas(frame),29.8f)
                    results.put(JSONObject().put("channel",channel).put("lines",title.lineCount).put("weight",weight))
                }
            }
        } finally {
            source.recycle()
            frame.recycle()
        }
        return results
    }
}
