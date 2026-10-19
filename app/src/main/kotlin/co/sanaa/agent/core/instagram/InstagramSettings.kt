package co.sanaa.agent.core.instagram
import android.content.Context
class InstagramSettings(context: Context) {
    private val prefs=context.getSharedPreferences("instagram_publishing",Context.MODE_PRIVATE)
    val enabled get()=prefs.getBoolean("enabled",false)
    val account get()=prefs.getString("account","").orEmpty()
    val mode get()=prefs.getString("mode","auto").orEmpty()
    val enabledAt get()=prefs.getLong("enabled_at",Long.MAX_VALUE)
    fun status(value:String) { prefs.edit().putString("status",value.take(400)).commit() }
    fun bindDetected(account:String):Boolean {
        if(!validAccount(account))return false
        return prefs.edit().putString("account",account).commit()
    }
    fun all():Map<String,Any> = mapOf("instagramEnabled" to enabled,"instagramAccount" to account,
        "instagramMode" to mode,"instagramStatus" to prefs.getString("status","Off; the signed-in Instagram profile is detected when enabled").orEmpty())
    fun set(key:String,value:Any):Boolean {
        when(key) {
            "instagramEnabled" -> { if(value !is Boolean)return false
                // Account discovery is read-only work queued before any post.
                if(value && account.isBlank())status("Detecting the currently signed-in Instagram profile")
                if(value && !enabled)prefs.edit().putLong("enabled_at",System.currentTimeMillis()).commit()
                prefs.edit().putBoolean("enabled",value).commit()
            }
            "instagramAccount" -> { val name=(value as? String)?.trim()?.removePrefix("@") ?: return false
                if(!validAccount(name))return false
                if(name!=account)prefs.edit().putBoolean("enabled",false).commit()
                prefs.edit().putString("account",name).commit()
            }
            "instagramMode" -> { if(value !in setOf("auto","post","reel"))return false;prefs.edit().putString("mode",value.toString()).commit() }
            else -> return false
        }
        return true
    }
    companion object { fun validAccount(value:String)=value.matches(Regex("[A-Za-z0-9._]{1,30}")) }
}
