package co.sanaa.agent.actions
/** Bind the exact observed own profile to one unchanged, short-lived editor. */
internal object InstagramAccountBindingPolicy {
    fun matches(expected:String,profile:String,ageMillis:Long,preparedWindow:Int,currentWindow:Int,
        explicitAccounts:List<String>,accountSwitchVisible:Boolean):Boolean =
        expected.isNotBlank() && profile.equals(expected,true) && ageMillis in 0L..120_000L &&
            preparedWindow>=0 && currentWindow==preparedWindow && !accountSwitchVisible &&
            explicitAccounts.all { it.equals(expected,true) }
}
