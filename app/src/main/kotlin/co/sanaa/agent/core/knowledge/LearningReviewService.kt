package co.sanaa.agent.core.knowledge

import android.content.Context
import co.sanaa.agent.core.TerminalShopIdentity
import org.json.JSONObject

/** First verified adapter is signed Terminal identity. Draft profiles cannot grant tenant authority. */
internal class LearningReviewService(private val context:Context,
    private val identity:()->TerminalShopIdentity={ TerminalShopIdentity.readFresh(context) },
    private val clock:()->Long=System::currentTimeMillis) {
    private val consent=LearningObservationConsent(context)
    data class Preparation(val scope:String,val name:String,val generation:Int)
    fun prepare():Preparation {
        val shop=identity();check(shop.sellerId>0 && shop.shopId>0 && shop.expiresAt>clock()/1000)
        check(shop.name.isNotBlank() && shop.name.length<=160 && shop.name.none { it=='\n' || it=='\r' || it=='\u0000' })
        return Preparation(shop.scope,shop.name,consent.generation())
    }
    fun allow(prepared:Preparation):JSONObject {
        val current=prepare();check(current.scope==prepared.scope && current.generation==prepared.generation) { "LEARNING_CONTEXT_CHANGED" }
        consent.grant(current.scope,current.generation,clock())
        return scopedStatus(current)
    }
    fun stop():JSONObject { consent.revoke();return JSONObject().put("stopped",true) }
    fun status():JSONObject=runCatching { scopedStatus(prepare()) }.getOrElse {
        JSONObject().put("businessVerified",false).put("state","BUSINESS_UNAVAILABLE")
            .put("reason","Business verification or recording state is unavailable. Stop remains available.")
    }
    private fun scopedStatus(prepared:Preparation):JSONObject {
        val snapshot=consent.snapshot(prepared.scope,clock())
        val status=JSONObject().put("businessVerified",true).put("businessName",prepared.name)
            .put("enabled",snapshot!=null).put("state",if(snapshot!=null)"RECORDING" else "NOT_ENABLED_FOR_THIS_BUSINESS")
            .put("otherScopeMayBeEnabled",snapshot==null && consent.globallyEnabled())
            .put("automatic_changes",false).put("production_score",JSONObject.NULL)
        if(snapshot!=null) {
            status.put("expiresAt",snapshot.until)
            try { status.put("report",LearningOutcomeReview(context).read(prepared.scope,clock())) }
            catch(_:Exception) { status.put("reviewUnavailable",true) }
        }
        return status
    }
}
