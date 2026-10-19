package co.sanaa.agent.actions
/** Select only the installed enabled exported main entry observed on TS. */
internal object InstagramMainLaunchPolicy {
    data class Candidate(val packageName:String,val activity:String,val enabled:Boolean,val exported:Boolean)
    fun choose(candidates:List<Candidate>):Candidate? = candidates.filter {
        it.packageName==InstagramDeviceSurface.PACKAGE && it.activity=="com.instagram.android.activity.MainTabActivity" &&
            it.enabled && it.exported
    }.distinct().singleOrNull()
}
