package co.sanaa.agent.actions

/** A receipt must join an owner-channel navigation and a matching row's fresh
 * upload-progress -> completion transition. Historical Published is insufficient. */
internal class ShortsUploadRowProof(private val title: String, private val channel: String, private val visibility: String) {
    private var anchored=false
    var progressObserved=false
        private set
    fun anchorOwnChannel(observed: String) { anchored=observed.equals(channel,true) && channel.isNotBlank();progressObserved=false }
    fun observe(screen: List<String>, row: List<String>?): Boolean {
        val otherHandle=screen.any { it.matches(Regex("@[A-Za-z0-9._-]+")) && !it.equals(channel,true) }
        if(!anchored || title.isBlank() || visibility.isBlank() || otherHandle ||
            PostingAccountWarning.reason(screen)!=null || ShortsDispatchGuards.onDetailsScreen(screen) ||
            !screen.any { it.equals("Your videos",true) } || row==null ||
            row.none { it.equals(title.take(100),true) } || row.none { it.equals(visibility,true) }) {
            progressObserved=false
            if(otherHandle || PostingAccountWarning.reason(screen)!=null ||
                !screen.any { it.equals("Your videos",true) } || ShortsDispatchGuards.onDetailsScreen(screen)) anchored=false
            return false
        }
        if(row.any { uploading(it) }) { progressObserved=true;return false }
        return progressObserved && row.any { complete(it) }
    }
    companion object {
        private val upload=Regex("(?i)Uploading(?:[.]{3}|…)?(?:[ \\p{Z}]+([0-9]{1,3}(?:[.,][0-9]{1,2})?)[ \\p{Z}]*%)?")
        fun uploading(value:String):Boolean {
            val match=upload.matchEntire(value.trim()) ?: return false
            val percent=match.groupValues[1]
            return percent.isBlank() || percent.replace(',','.').toDoubleOrNull()?.let { it in 0.0..100.0 }==true
        }
        private fun complete(value: String)=value.equals("Upload complete",true)||value.equals("Upload completed",true)||value.equals("Uploaded",true)||value.equals("Published",true)
        fun hasUploadState(row: List<String>)=row.any { uploading(it)||complete(it) }
    }
}
