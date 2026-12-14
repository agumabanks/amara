package co.sanaa.agent.actions
/** Select only the installed enabled exported main entry observed on TS. */
internal object InstagramMainLaunchPolicy {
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
