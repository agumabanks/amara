package co.sanaa.agent.core.instagram
import android.content.Context
/** Preparation only. Existing publication receipts independently forbid recovery. */
internal class InstagramPreparationRetryClock(context:Context) {
    private val prefs=context.getSharedPreferences("instagram_preparation_retry",Context.MODE_PRIVATE)
    fun eligibleAt(base:String):Long=prefs.getLong(base,0L)
    fun channelEligibleAt(account:String,scope:String):Long {
        val key="channel:instagram:$account:$scope"
        // A newly installed fix may reconsider preparation once. Same-build
        // process restarts retain the cooldown; no publication receipt is reset.
        return if(prefs.getInt("build:$key",0)>=co.sanaa.agent.BuildConfig.VERSION_CODE)
            prefs.getLong(key,0L) else 0L
    }
    @Synchronized fun failed(base:String,now:Long=System.currentTimeMillis()) {
        require(base.isNotBlank() && now>0)
        check(prefs.edit().putLong(base,now+COOLDOWN_MS)
            .putLong("channel:"+base.substringBeforeLast(":"),now+COOLDOWN_MS)
            .putInt("build:channel:"+base.substringBeforeLast(":"),co.sanaa.agent.BuildConfig.VERSION_CODE).commit())
    }
    companion object { const val COOLDOWN_MS=30*60_000L }
}
