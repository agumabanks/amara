package co.sanaa.agent.actions
/** Select only the installed enabled exported main entry observed on TS. */
internal object InstagramMainLaunchPolicy {
    fun profileUrl(account:String):String? {
        if(!account.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._]{0,29}")) ||
            account.endsWith('.') || ".." in account)return null
        return "https://www.instagram.com/$account/"
    }

    // TPS can retain a share modal above MainTabActivity. Reorder the existing
    // main activity without clearing the editor or resetting Instagram's task.
    const val flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
        android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
    data class Candidate(val packageName:String,val activity:String,val enabled:Boolean,val exported:Boolean)
    fun choose(candidates:List<Candidate>):Candidate? = candidates.filter {
        it.packageName==InstagramDeviceSurface.PACKAGE && it.activity=="com.instagram.android.activity.MainTabActivity" &&
            it.enabled && it.exported
    }.distinct().singleOrNull()
}

/** One recovery per account read. Ignore transient loading and changes of window or tab. */
internal class InstagramBlankNavigation {
    private var first:Long?=null
    private var previous:Pair<Int,String>?=null
    private var attempted=false
    fun observe(now:Long, window:Int, tab:String?):Boolean {
        if(attempted)return false
        if(window<0 || tab !in setOf("feed_tab","profile_tab")) {
            previous=null
            first=null
            return false
        }
        val key=window to tab.orEmpty()
        if(previous!=key) {
            previous=key
            first=now
            return false
        }
        if(now-(first ?: now)<4000L)return false
        attempted=true
        return true
    }
}
