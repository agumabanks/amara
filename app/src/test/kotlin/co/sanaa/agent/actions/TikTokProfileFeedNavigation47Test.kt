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
    private fun phoneFeed(): Pair<TikTokSoundSelection.Frame, List<TikTokProfileFeedNavigation.Field>> {
        val old=captured()
        val p=old.packageName+":id/"
        val seed=old.nodes.first().copy(text="",description="",visible=true,enabled=true,editable=false,clickable=true)
        val tabs=listOf("q3z" to "Home","q3y" to "Friends","q3v" to "Create","q40" to "Inbox","q41" to "Profile")
            .mapIndexed { i,(id,name) -> seed.copy(path="bar/$i",parent="bar",id=p+id,description=name,
                selected=i==0,bounds=TikTokSoundSelection.Bounds(i*144,1490,i*144+144,1600)) }
        val fields=(1..2).map { seed.copy(path="video/$it",parent="video",editable=true,id="",className="android.widget.EditText",
            bounds=TikTokSoundSelection.Bounds(300,100*it,350,100*it+30)) }
        val video=seed.copy(path="video",id=p+"long_press_layout",description="Video",bounds=TikTokSoundSelection.Bounds(0,0,720,1490))
        val frame=old.copy(nodes=tabs+fields+video+listOf(video.copy(path="title",id=p+"title",text="Creator"),
            video.copy(path="like",id=p+"gg9",description="Like video 2"),
            video.copy(path="share",id=p+"gg9",description="Share video 1")))
        val inputs=fields.map { TikTokProfileFeedNavigation.Field("","","",false,it.packageName,it.windowId,it.bounds) }
        return frame to inputs
    }

    @Test fun searchOnlyUsesThePublicHeaderWithFreshUnfocusedFeedOverlays() {
        val (original, inputs) = phoneFeed()
        val p = original.packageName + ":id/"
        val seed = original.nodes.first().copy(text="",description="",selected=false,clickable=false)
        val bar = seed.copy(id=p+"tabs",path="bar",parent="root",bounds=TikTokSoundSelection.Bounds(0,1490,720,1600))
        val heading = seed.copy(id="android:id/text1",path="heading",text="For You",selected=true,
            bounds=TikTokSoundSelection.Bounds(280,70,410,150))
        val search = seed.copy(id=p+"new_search",path="icon",description="Search",clickable=true,
            className="android.widget.ImageView",bounds=TikTokSoundSelection.Bounds(615,70,690,150))
        val base = original.nodes.map { if(it.parent=="bar") it.copy(className="android.widget.FrameLayout") else it }
        val f = original.copy(nodes=base+bar+heading+search)
        assertNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.SEARCH))
        assertEquals(search,TikTokAdaptiveNavigation.feedSearch(f,inputs))
        assertNull(TikTokAdaptiveNavigation.feedSearch(f,inputs.map { it.copy(focused=true) }))
        assertNull(TikTokAdaptiveNavigation.feedSearch(f,emptyList()))
        for(nodes in listOf(f.nodes-heading, f.nodes-bar, f.nodes+search.copy(path="duplicate"),
            f.nodes-search+search.copy(id=p+"tv_bar_search"), f.nodes-search+search.copy(windowId=9),
            f.nodes-search+search.copy(bounds=TikTokSoundSelection.Bounds(610,900,690,1000)),
            f.nodes+heading.copy(path="popup",className="android.app.Dialog"),
            f.nodes+heading.copy(path="warning",text="Account warning",enabled=false),
            f.nodes.map { if (it.editable) it.copy(text="Owner draft") else it }))
            assertNull(TikTokAdaptiveNavigation.feedSearch(f.copy(nodes=nodes),inputs))
    }

    @Test fun staleOppoHighlightAllowsOnlyObservationUntilHomeBinds() {
        val (original, _) = phoneFeed()
        val p = original.packageName + ":id/"
        val seed = original.nodes.first().copy(parent="header",text="",description="",selected=false,clickable=false)
        val bar = seed.copy(id=p+"tabs",path="bar",parent="root",bounds=TikTokSoundSelection.Bounds(0,1490,720,1600))
        val heading = seed.copy(id="android:id/text1",path="heading",text="For You",selected=true,
            bounds=TikTokSoundSelection.Bounds(280,70,410,150))
        val search = seed.copy(id=p+"ls6",path="icon",description="Search",clickable=true,
            className="android.widget.ImageView",bounds=TikTokSoundSelection.Bounds(615,70,690,150))
        val tabs = original.nodes.filter { it.parent == "bar" }.map { it.copy(className="android.widget.FrameLayout") }
        val fresh = original.copy(nodes=tabs+bar+heading+search)
        val stale = fresh.copy(nodes=fresh.nodes.map { if(it.parent=="bar") it.copy(selected=it.id==p+"q41") else it })
        assertTrue(TikTokAdaptiveNavigation.settlingPhoneFeed(stale))
        assertNull(TikTokAdaptiveNavigation.feedSearch(stale, emptyList()))
        assertFalse(TikTokAdaptiveNavigation.settlingPhoneFeed(fresh))
        assertEquals(search,TikTokAdaptiveNavigation.feedSearch(fresh, emptyList()))
        for(nodes in listOf(stale.nodes-search, stale.nodes-heading, stale.nodes-bar,
            stale.nodes+search.copy(path="other"), stale.nodes+seed.copy(text="Profile menu"),
            stale.nodes+seed.copy(editable=true), stale.nodes+seed.copy(text="Post"),
            stale.nodes+seed.copy(className="android.app.Dialog"), stale.nodes+seed.copy(windowId=55)))
            assertFalse(TikTokAdaptiveNavigation.settlingPhoneFeed(stale.copy(nodes=nodes)))
    }

    @Test fun oppo4824HomeOverlaysNeedAllFiveTabsAndNoDraft() {
        val (frame,inputs) = phoneFeed()
        assertTrue(TikTokProfileFeedNavigation.canLeave(frame,inputs))
        for(n in frame.nodes)assertFalse(TikTokProfileFeedNavigation.canLeave(frame.copy(nodes=frame.nodes-n),inputs))
        assertFalse(TikTokProfileFeedNavigation.canLeave(frame,inputs.map { it.copy(focused=true) }))
        assertFalse(TikTokProfileFeedNavigation.canLeave(frame,inputs.map { it.copy(text="draft") }))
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
