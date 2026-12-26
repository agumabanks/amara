package co.sanaa.agent.core.instagram
import co.sanaa.agent.core.CapabilityIds
import co.sanaa.agent.core.SideEffectState
import co.sanaa.agent.core.work.WorkKind
import org.json.JSONObject
internal object InstagramCrossPostPolicy {
    fun publicSource(kind:WorkKind,capability:String,payload:JSONObject,state:SideEffectState):Boolean =
        state==SideEffectState.VERIFIED && payload.optString("shop_scope").isNotBlank() &&
            payload.optJSONObject("ad")!=null && payload.optString("image_url").isNotBlank() &&
            ((kind==WorkKind.TIKTOK_POST_PUBLISH && capability==CapabilityIds.POST_TIKTOK) ||
                (kind==WorkKind.WA_BROADCAST && payload.optBoolean("status_media") && capability==CapabilityIds.POST_WHATSAPP_MEDIA_STATUS))
    fun newVerifiedSource(state:SideEffectState,capability:String,publishedAt:Long,enabledAt:Long):Boolean =
        state==SideEffectState.VERIFIED && publishedAt>=enabledAt &&
            capability in setOf(CapabilityIds.POST_TIKTOK,CapabilityIds.POST_WHATSAPP_MEDIA_STATUS)
    fun format(mode:String,source:String)=when(mode) { "post" -> "photo";"reel" -> "video";else -> if(source=="photo") "photo" else "video" }
    fun contentIdentity(payload:JSONObject):String = co.sanaa.agent.core.ContentHashing.hash(
        payload.optString("image_url")+"|"+payload.optString("caption").ifBlank { payload.optString("message") }+"|"+
            payload.optJSONObject("ad").toString())
    fun key(account:String,shop:String,sourceKey:String)= "instagram:$account:$shop:$sourceKey"
}
