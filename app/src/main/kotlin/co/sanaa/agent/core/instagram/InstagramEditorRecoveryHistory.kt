package co.sanaa.agent.core.instagram
import co.sanaa.agent.core.*
import org.json.JSONObject
/** Historical binding for preserving an Amara editor, never authorizing publication. */
internal object InstagramEditorRecoveryHistory {
    fun matches(account:String,scope:String,caption:String,workKey:String,status:String,payload:JSONObject,
                record:SideEffectTransaction?,now:Long,sourceVerified:Boolean=false,jobCreatedAt:Long=0L):Boolean {
        if(account.isBlank() || scope.isBlank() || caption.isBlank() || status!="COMPLETED" || !sourceVerified ||
            now-jobCreatedAt !in 0L..86_400_000L || payload.optJSONObject("ad")==null || payload.optString("image_url").isBlank() ||
            payload.optString("instagram_account")!=account || payload.optString("shop_scope")!=scope ||
            payload.optString("caption").ifBlank { payload.optString("message") }!=caption)return false
        val base=InstagramCrossPostPolicy.key(account,scope,InstagramCrossPostPolicy.contentIdentity(payload))
        fun bound(key:String)=key==base || Regex("${Regex.escape(base)}:preparation:[0-9]+(?::retry:[0-9]+)?").matches(key)
        if(!bound(workKey))return false
        // A preparation can stop before claiming an upload. Saving its exact
        // generated editor is local preservation, never permission to publish it.
        if(record==null)return true
        return record.capability==CapabilityIds.POST_INSTAGRAM && record.target==account && bound(record.idempotencyKey) &&
            record.state in setOf(SideEffectState.UNCERTAIN,SideEffectState.VERIFIED) &&
            now-record.createdAt in 0L..86_400_000L
    }
}
