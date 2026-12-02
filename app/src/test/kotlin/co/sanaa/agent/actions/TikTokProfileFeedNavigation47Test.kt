package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokProfileFeedNavigation47Test {
    private fun captured():TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/anonymous-empty-feed-native.json")!!.bufferedReader().use{it.readText()})
        val a=raw.getJSONArray("nodes");val window=raw.getInt("window_id")
        val nodes=(0 until a.length()).map { i -> val x=a.getJSONObject(i)
            TikTokSoundSelection.Node(x.getString("path"),x.optString("parent").takeIf{it.isNotBlank()},x.getString("package"),window,
                x.getString("id"),x.getString("class"),x.getString("text"),x.getString("description"),
                TikTokSoundSelection.Bounds(x.getInt("left"),x.getInt("top"),x.getInt("right"),x.getInt("bottom")),
                clickable=x.getBoolean("clickable"),selected=x.getBoolean("selected"),editable=x.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(raw.getString("package"),window,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    // Native export lacks focus; the production caller must supply the live isFocused value.
    private fun field(f:TikTokSoundSelection.Frame)=f.nodes.single{it.editable}.let {
        TikTokProfileFeedNavigation.Field(it.id,it.text,it.description,false,it.packageName,it.windowId,it.bounds) }
    @Test fun exactCapturedOrdinaryPhotoFeedPermitsReadOnlyNavigation() {
        val f=captured();assertTrue(TikTokProfileFeedNavigation.canLeave(f,listOf(field(f))))
    }
    @Test fun oppo48FeedRequiresTheCompleteObservedBundle() {
        val ids = mapOf("oph" to "ose", "opg" to "osd", "opd" to "osa", "opi" to "osf",
            "opj" to "osg", "g8g" to "gfl", "pq8" to "psj")
        val original = captured()
        val frame = original.copy(nodes = original.nodes.map { node ->
            val id = ids[node.id.substringAfterLast('/')]
            if (id == null) node else node.copy(id = "${original.packageName}:id/$id")
        })
        val input = field(frame)
        assertTrue(TikTokProfileFeedNavigation.canLeave(frame, listOf(input)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(frame, listOf(input.copy(focused = true))))
        val missingSound = frame.copy(nodes = frame.nodes.filterNot { it.id.endsWith("/psj") })
        assertFalse(TikTokProfileFeedNavigation.canLeave(missingSound, listOf(input)))
    }

    @Test fun focusTextNamedForeignAndAdditionalInputsRemainHeld() {
        val f=captured();val v=field(f)
        for(x in listOf(v.copy(focused=true),v.copy(text="Unsent text"),v.copy(id="caption"),v.copy(description="Type here"),
            v.copy(packageName="other.app"),v.copy(windowId=f.windowId+1)))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(x)))
        val n=f.nodes.single{it.editable}.copy(path="extra",bounds=TikTokSoundSelection.Bounds(1,1,20,20))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes+n),listOf(v,v.copy(bounds=n.bounds))))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(packageName="other.app"),listOf(v)))
    }
    @Test fun MixedResourcesMissingControlsAndDifferentTabBarRemainHeld() {
        val f=captured();val v=listOf(field(f))
        for(id in listOf("oph","opg","opd","opi","opj","g8g","pq8","long_press_layout","title","user_avatar")) {
            assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.filterNot{it.id.endsWith(":id/$id")}),v))
        }
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith(":id/g8g"))it.copy(id=it.id.replace("g8g","g75")) else it }),v))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith(":id/opj"))it.copy(parent="different") else it }),v))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith(":id/oph"))it.copy(selected=false) else it }),v))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.map{
            if(it.id.endsWith(":id/opj"))it.copy(visible=false) else it }),v))
    }
    @Test fun ComposerControlsCannotBePassedEvenWithPublicFeedBehindThem() {
        val f=captured();val v=listOf(field(f))
        for(label in listOf("Post","Next","Your Story","Save draft","Discard")) {
            val n=f.nodes.first().copy(path="composer",text=label,bounds=TikTokSoundSelection.Bounds(1,1,20,20))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes+n),v))
        }
    }
    @Test fun CapturedHeaderSearchAcceptsCurrentUnlabelledVariantButRejectsOtherLabels() {
        val n=captured().nodes.single{it.id.endsWith(":id/kap")}
        assertTrue(n.clickable);assertEquals("android.widget.ImageView",n.className)
        assertTrue(TikTokSocialControls.globalSearch(n.id,n.description))
        assertTrue(TikTokSocialControls.globalSearch(n.id,""))
        assertFalse(TikTokSocialControls.globalSearch(n.id,"Search sounds"))
        assertFalse(TikTokSocialControls.globalSearch("other.app:id/kap","Search"))
        assertFalse(TikTokSocialControls.globalSearch("${TikTokSoundSelection.PACKAGE}:id/unknown","Search"))
    }
}
