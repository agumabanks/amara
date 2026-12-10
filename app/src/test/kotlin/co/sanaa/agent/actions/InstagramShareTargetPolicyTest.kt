package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class InstagramShareTargetPolicyTest {
    private fun candidate(name:String,label:String,pkg:String="com.instagram.android",enabled:Boolean=true,exported:Boolean=true)=
        InstagramShareTargetPolicy.Candidate(pkg,name,label,enabled,exported)
    @Test fun useOnlyInstalledExactReelHandlerDespiteAndroidPreselection() {
        val rows=listOf(candidate("direct","Messages"),candidate("feed","Feed"),candidate("story","Stories"),
            candidate("com.instagram.share.handleractivity.ReelShareHandlerActivity","Instagram"))
        assertEquals(rows.last(),InstagramShareTargetPolicy.choose(rows,true))
        assertEquals(rows[1],InstagramShareTargetPolicy.choose(rows,false))
    }
    @Test fun differentInstalledVersionsCanExposeTheirOwnDestinationLabels() {
        val reel=candidate("new.version.ReelsHandler","Reels")
        assertEquals(reel,InstagramShareTargetPolicy.choose(listOf(reel),true))
    }
    @Test fun messagesStoriesForeignAndDisabledHandlersAreNeverChosen() {
        for(row in listOf(candidate("direct","Messages"),candidate("story","Stories"),candidate("other","Reels","foreign"),
            candidate("reel","Reels",enabled=false),candidate("reel","Reels",exported=false)))
            assertNull(InstagramShareTargetPolicy.choose(listOf(row),true))
    }
    @Test fun ambiguousTargetsFailClosedButDuplicateIntentFiltersDoNot() {
        val first=candidate("one","Reels");val second=candidate("two","Reels")
        assertNull(InstagramShareTargetPolicy.choose(listOf(first,second),true))
        assertEquals(first,InstagramShareTargetPolicy.choose(listOf(first,first),true))
    }
}
