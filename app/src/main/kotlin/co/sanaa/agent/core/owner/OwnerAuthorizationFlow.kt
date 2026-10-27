package co.sanaa.agent.core.owner

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** System credential UI owns secret entry. No reusable authorization token crosses Flutter. */
internal class OwnerAuthorizationFlow(private val activity: Activity) {
    private val challenge=OwnerActionChallenge()
    private data class Action(val code:Int,val request:OwnerActionChallenge.Request,val result:MethodChannel.Result,
                              val authorized:suspend ()->Any?)
    private var action:Action?=null
    fun request(request:OwnerActionChallenge.Request,description:String,result:MethodChannel.Result,authorized:suspend ()->Any?) {
        if(action!=null || OwnerActionChallenge.authenticationPending()) {
            result.error("OWNER_AUTH_BUSY","Finish the current owner confirmation first.",null);return
        }
        val manager=activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if(manager?.isDeviceSecure!=true) {
            result.error("OWNER_AUTH_UNAVAILABLE","Set a secure device screen lock before using owner-only changes.",null);return
        }
        val intent=manager.createConfirmDeviceCredentialIntent("Amara owner authorization",description)
        if(intent==null || activity.isFinishing || activity.isDestroyed) {
            result.error("OWNER_AUTH_UNAVAILABLE","Owner confirmation is unavailable. Nothing was authorized.",null);return
        }
        try {
            val credentialPackage=intent.`package` ?: intent.component?.packageName ?: error("OWNER_AUTH_IMPLICIT_INTENT")
            val packagePrefs=activity.getSharedPreferences("owner_authorization_codes",Context.MODE_PRIVATE)
            val known=packagePrefs.getStringSet("credential_packages",emptySet()).orEmpty().toSet()
            check(known.size<32 || credentialPackage in known)
            check(packagePrefs.edit().putStringSet("credential_packages",known+credentialPackage).commit())
            val code=allocateCode(activity)
            challenge.begin(code,request)
            action=Action(code,request,result,authorized)
            activity.startActivityForResult(intent,code)
        } catch (_:Exception) {
            challenge.cancel();action=null
            result.error("OWNER_AUTH_UNAVAILABLE","Owner confirmation could not start. Nothing was authorized.",null)
        }
    }
    fun onActivityResult(code:Int,resultCode:Int):Boolean {
        val selected=action?.takeIf { it.code==code } ?: return false
        action=null
        val outcome=challenge.finish(code,resultCode==Activity.RESULT_OK)
        if(outcome !is OwnerActionChallenge.Outcome.Authorized || outcome.request!=selected.request) {
            selected.result.error("OWNER_AUTH_NOT_GRANTED","Owner confirmation was cancelled or expired. Nothing was authorized.",null)
            return true
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val value=selected.authorized()
                withContext(Dispatchers.Main) { runCatching { selected.result.success(value) } }
            } catch (_:Exception) {
                withContext(Dispatchers.Main) { runCatching { selected.result.error("OWNER_ACTION_UNAVAILABLE",
                    "The protected change could not complete. Reload the saved record before trying again.",null) } }
            }
        }
        return true
    }
    fun close() {
        challenge.cancel()
        action?.let { runCatching { it.result.error("OWNER_AUTH_CANCELLED","Owner confirmation was closed.",null) } }
        action=null
    }
    companion object {
        private val codeLock=Any()
        /** Never reuse a request code: old system responses cannot authorize a different action. */
        internal fun allocateCode(context:Context):Int=synchronized(codeLock) {
            val prefs=context.getSharedPreferences("owner_authorization_codes",Context.MODE_PRIVATE)
            val next=prefs.getInt("next",32000)
            check(next in 32000..65000) { "OWNER_AUTH_CODE_LIMIT" }
            check(prefs.edit().putInt("next",next+1).commit()) { "OWNER_AUTH_CODE_PERSIST_FAILED" }
            next
        }
    }
}
