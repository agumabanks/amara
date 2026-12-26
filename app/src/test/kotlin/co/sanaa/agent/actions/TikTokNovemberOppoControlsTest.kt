package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokNovemberOppoControlsTest {
    @Test fun commentHintFallbackStillRequiresTheSdkHintFlag() {
        assertTrue(TikTokCommentHint.shown(true,null,"Add comment..."))
        assertTrue(TikTokCommentHint.shown(true,"Add comment...",null))
        assertFalse(TikTokCommentHint.shown(false,null,"Add comment..."))
        assertFalse(TikTokCommentHint.shown(true,"Different hint","Add comment..."))
        assertFalse(TikTokCommentHint.shown(true,null,"Unsent owner comment"))
    }
    @Test fun staleSdkHintCannotHideTypedText() {
        assertTrue(TikTokCommentHint.shown(true,"Add comment...","Add comment..."))
        assertTrue(TikTokCommentHint.shown(true,"Add comment...",""))
        assertFalse(TikTokCommentHint.shown(true,"Add comment...","Unsent owner comment"))
        assertFalse(TikTokCommentHint.shown(true,"Add comment...","Add comment... edited"))
    }
    @Test fun staleEmptyFieldCannotAuthorizeLeavingChangedDraftOrAnotherWindow() {
        val raw=frame("oppo-feed")
        val edit=TikTokSoundSelection.Node("empty",null,raw.packageName,1,"","android.widget.EditText","","",
            TikTokSoundSelection.Bounds(10,1300,500,1350),editable=true)
        val field=TikTokProfileFeedNavigation.Field("","","",false,raw.packageName,1,edit.bounds)
        fun allowed(vararg current:TikTokSoundSelection.Node)=TikTokProfileFeedNavigation.canLeave(
            raw.copy(nodes=raw.nodes+current),listOf(field))
        assertTrue(allowed(edit))
        assertFalse(allowed(edit.copy(text="Owner draft")))
        assertFalse(allowed(edit.copy(id=raw.packageName+":id/caption")))
        assertFalse(allowed(edit.copy(description="Caption")))
        assertFalse(allowed(edit,edit.copy(path="other",windowId=2,text="Owner draft")))
        assertFalse(allowed(edit,edit.copy(path="other",enabled=false,text="Owner draft")))
        assertFalse(allowed(edit,edit.copy(path="submit",editable=false,description="Send")))
        assertFalse(allowed(edit,edit.copy(path="warning",editable=false,className="android.app.Dialog")))
    }
    @Test fun anonymousHintFlagAloneCannotHideArbitraryEditorContent() {
        val raw=frame("oppo-feed")
        val edit=TikTokSoundSelection.Node("empty",null,raw.packageName,1,"","android.widget.EditText","Owner draft","",
            TikTokSoundSelection.Bounds(10,1300,500,1350),editable=true)
        val input=TikTokProfileFeedNavigation.Field("",edit.text,"",false,raw.packageName,1,edit.bounds,showingHint=true)
        assertFalse(TikTokProfileFeedNavigation.canLeave(raw.copy(nodes=raw.nodes+edit),listOf(input)))
    }
    @Test fun foregroundPhotoIgnoresInactiveCacheOnlyWithIndependentEmptyEditorProof() {
        val original=frame("oppo-expanded-photo")
        val staleEditor=original.nodes.single {it.editable}.copy(id="${original.packageName}:id/el7",
            path="cached/0",parent="cached",enabled=false,clickable=false)
        val staleBody=original.nodes.single {it.id.endsWith("/ssx")}.copy(
            path="cached/body",parent="cached",enabled=false,text="Inactive synthetic caption")
        val cached=original.copy(nodes=original.nodes+staleEditor+staleBody)
        assertNull(TikTokPublicPhotoReader.read(cached,true))
        val proof=TikTokPublicPhotoReader.read(cached,true,inactiveEditorsProvenEmpty=true)!!
        assertEquals(TikTokPublicPhotoReader.read(original,true)!!.caption,proof.caption)
        assertTrue(proof.back!!.id.endsWith("/btw"))
        assertTrue(proof.commentsControl!!.id.endsWith("/sry"))
        for(editor in listOf(staleEditor.copy(text="Unsent owner comment"),staleEditor.copy(id="caption",text=""),
            staleEditor.copy(enabled=true)))assertNull(TikTokPublicPhotoReader.read(
                original.copy(nodes=original.nodes+editor),true,inactiveEditorsProvenEmpty=true))
        assertNull(TikTokPublicPhotoReader.read(cached.copy(nodes=cached.nodes+staleEditor.copy(path="cached/duplicate")),
            true,inactiveEditorsProvenEmpty=true))
        assertNull(TikTokPublicPhotoReader.read(cached.copy(nodes=cached.nodes+staleBody.copy(
            path="cached/warning",text="Security verification")),true,inactiveEditorsProvenEmpty=true))
    }
    private fun frame(name:String):TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/tiktok/20261113/$name.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val rows=doc.getElementsByTagName("node")
        val nodes=(0 until rows.length).map { i ->
            val n=rows.item(i) as Element
            val b=n.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(n.getAttribute("path"),n.getAttribute("parent").takeIf(String::isNotBlank),
                n.getAttribute("package"),1,n.getAttribute("id"),n.getAttribute("class"),n.getAttribute("text"),
                n.getAttribute("description"),TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),
                clickable=n.getAttribute("clickable")=="true",selected=n.getAttribute("selected")=="true",
                editable=n.getAttribute("editable")=="true")
        }
        val viewport=doc.documentElement.getAttribute("bounds").takeIf(String::isNotBlank)?.split(',')?.map(String::toInt)
        val bounds=if(viewport==null)TikTokSoundSelection.Bounds(0,0,720,1600)
            else TikTokSoundSelection.Bounds(viewport[0],viewport[1],viewport[2],viewport[3])
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,bounds,nodes)
    }
    @Test fun nativeCommentWindowReturnRequiresProvenEmptyInputAndExactFooter() {
        val raw=frame("oppo-comment-composer")
        val f=raw.copy(nodes=raw.nodes.map {if(it.editable)it.copy(text="Add comment...") else it})
        assertTrue(TikTokPhotoCommentComposer.canLeaveEmpty(f,true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(f,false))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(raw.copy(nodes=raw.nodes.map {
            if(it.editable)it.copy(text="Unsent owner comment") else it}),true))
        for(id in listOf("/i2u","/wq4","/m5h","/ly5","/mp7"))assertFalse(
            TikTokPhotoCommentComposer.canLeaveEmpty(f.copy(nodes=f.nodes.filterNot {it.id.endsWith(id)}),true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(f.copy(packageName="other.app"),true))
        val editor=f.nodes.single {it.editable}
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(f.copy(nodes=f.nodes+editor.copy(path="extra")),true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(frame("oppo-public-video-empty-footer"),true))
    }
    @Test fun oppo4824ReturnsOnlyFromThePublicViewerWithAnEmptyFooter() {
        val pkg=TikTokSoundSelection.PACKAGE
        fun node(id:String,parent:String?,l:Int,t:Int,r:Int,b:Int,text:String="",description:String="",
                 type:String="ViewGroup")=TikTokSoundSelection.Node(id,parent,pkg,1,"$pkg:id/$id","android.widget.$type",
            text,description,TikTokSoundSelection.Bounds(l,t,r,b),clickable=true,editable=id=="g4y")
        val nodes=listOf(
            node("long_press_layout",null,0,0,720,1490,description="Video"),
            node("g4w",null,0,1490,720,1544),
            node("g4y","g4w",54,1501,412,1544,"Add comment...",type="EditText"),
            node("kk8",null,0,64,720,181),
            node("ddr","kk8",13,64,130,181,description="Back",type="ImageView"),
            node("pon","kk8",130,82,684,163),node("pop","pon",130,82,519,163),
            node("tv_search_sug_word","pop",207,101,492,144,"branding"),
            node("tv_bar_search","pon",520,82,684,163,"Search"))
        val f=TikTokSoundSelection.Frame(pkg,1,TikTokSoundSelection.Bounds(0,0,720,1544),nodes)
        assertEquals("ddr",TikTokPublicVideoReturn.back(f,true)?.path)
        assertNull(TikTokPublicVideoReturn.back(f,false))
        for (n in nodes) assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=nodes-n),true))
        assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=nodes.map {
            if(it.editable)it.copy(text="My unsent draft") else it }),true))
        assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=nodes+nodes[2].copy(path="extra")),true))
    }

    @Test fun currentVideoViewerCanReturnOnlyThroughItsOwnEmptyFooterAndHeader() {
        val f=frame("oppo-public-video-empty-footer")
        assertEquals("${f.packageName}:id/btm",TikTokPublicVideoReturn.back(f,true)!!.id)
        assertNull(TikTokPublicVideoReturn.back(f,false))
        for(id in listOf("/long_press_layout","/tv_search_sug_word","/tv_bar_search"))
            assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=f.nodes.filterNot {it.id.endsWith(id)}),true))
        assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=f.nodes.map {
            if(it.editable)it.copy(text="Unsent owner comment") else it}),true))
        val editor=f.nodes.single {it.editable}
        assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=f.nodes+editor.copy(path="extra")),true))
        assertNull(TikTokPublicVideoReturn.back(f.copy(nodes=f.nodes.map {
            if(it.id.endsWith("/btm"))it.copy(parent="other",description="Discard") else it}),true))
        assertNull(TikTokPublicVideoReturn.back(frame("oppo-comment-composer"),true))
    }
    @Test fun oppo4824HomeOverProfileAllowsRefreshButNeverAccountProof() {
        val original=frame("oppo-stale-home-own-profile")
        val ids=mapOf("opf" to "q3z","ope" to "q3y","opb" to "q3v","opg" to "q40","oph" to "q41",
            "tbv" to "uq6","t92" to "umb","alt" to "c7p")
        val f=original.copy(nodes=original.nodes.map { n ->
            ids[n.id.substringAfter(":id/")]?.let { n.copy(id="${original.packageName}:id/$it") } ?: n })
        assertTrue(TikTokAdaptiveNavigation.inconsistentOwnProfile(f))
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f))
        for(id in ids.values)assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(
            f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/$id") })))
        assertTrue(TikTokSocialControls.globalSearch("${f.packageName}:id/ls6","Search"))
        assertFalse(TikTokSocialControls.globalSearch("${f.packageName}:id/ls6",""))
    }
    @Test fun staleHomeSelectionOverCompleteOwnBodyAdmitsRefreshOnly() {
        val f=frame("oppo-stale-home-own-profile")
        assertTrue(TikTokAdaptiveNavigation.inconsistentOwnProfile(f))
        // The original identity reader MUST still reject this contradictory tree.
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f))
        val selected=f.copy(nodes=f.nodes.map {when {
            it.id.endsWith("/opf")->it.copy(selected=false)
            it.id.endsWith("/oph")->it.copy(selected=true)
            else->it
        }})
        assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(selected))
    }
    @Test fun incompleteForeignDraftOrWarningTreesCannotRefreshTheWindow() {
        val f=frame("oppo-stale-home-own-profile")
        for(label in listOf("Private videos","Profile menu","Business Suite","Followers","Videos"))
            assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(f.copy(nodes=f.nodes.filterNot {
                it.text.ifBlank {it.description}.trim()==label})))
        for(id in listOf("/t92","/tbv","/oph"))assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(
            f.copy(nodes=f.nodes.filterNot {it.id.endsWith(id)})))
        assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(f.copy(packageName="other.app")))
        val handle=f.nodes.single {it.id.endsWith("/t92")}
        assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(f.copy(nodes=f.nodes+handle.copy(path="duplicate"))))
        for(label in listOf("Send","Post","Discard","Log in"))assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(
            f.copy(nodes=f.nodes+handle.copy(path="unsafe",text=label))))
        assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(f.copy(nodes=f.nodes+
            handle.copy(path="draft",editable=true,text="Unsent draft"))))
        assertFalse(TikTokAdaptiveNavigation.inconsistentOwnProfile(frame("oppo-feed")))
    }
    @Test fun currentFeedBundleAllowsOnlyAnEmptyUnfocusedAnonymousField() {
        val raw=frame("oppo-feed")
        val empty=TikTokSoundSelection.Node("empty",null,raw.packageName,1,"","android.widget.EditText","","",
            TikTokSoundSelection.Bounds(10,1300,500,1350),editable=true)
        val f=raw.copy(nodes=raw.nodes+empty)
        val field=TikTokProfileFeedNavigation.Field("","","",false,f.packageName,1,empty.bounds)
        assertTrue(TikTokProfileFeedNavigation.canLeave(f,listOf(field)))
        val hint=field.copy(text="Add comment",showingHint=true)
        val hintedFrame=f.copy(nodes=f.nodes.map { if(it.path==empty.path) it.copy(text=hint.text) else it })
        assertTrue(TikTokProfileFeedNavigation.canLeave(hintedFrame,listOf(hint)))
        assertFalse(TikTokProfileFeedNavigation.canLeave(hintedFrame,listOf(hint.copy(showingHint=false))))
        assertFalse(TikTokProfileFeedNavigation.canLeave(hintedFrame,listOf(hint.copy(focused=true))))
        assertTrue(TikTokSocialControls.globalSearch("${f.packageName}:id/kax","Search"))
        assertFalse(TikTokSocialControls.globalSearch("${f.packageName}:id/kax","Search sounds"))
        assertTrue("hy0" in TikTokSocialControls.ids("hu0"))
        assertTrue("btn" in TikTokSocialControls.ids("bs5"))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(field.copy(text="Unsent draft"))))
        assertFalse(TikTokProfileFeedNavigation.canLeave(f,listOf(field.copy(focused=true))))
        for(id in listOf("opf","ope","opb","opg","oph","g_d","pq1","user_avatar"))
            assertFalse(TikTokProfileFeedNavigation.canLeave(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/"+id) }),listOf(field)))
    }
    @Test fun currentOwnProfileHasExactAccountAndAStoryPhotoOutsideTheCreateControl() {
        val f=frame("oppo-profile")
        assertNotNull(TikTokAdaptiveNavigation.ownerHandle(f))
        val point=TikTokOwnStorySurface.openPoint(f,"@syntheticshop")!!
        assertFalse(f.nodes.single { it.description=="Create a Story" }.bounds.contains(point.first,point.second))
        assertNull(TikTokOwnStorySurface.openPoint(f,"@other"))
        assertNull(TikTokOwnStorySurface.openPoint(f.copy(nodes=f.nodes.map {
            if(it.description=="Profile")it.copy(selected=false) else it }),"@syntheticshop"))
    }
    private fun profile4824(compact:Boolean = false):TikTokSoundSelection.Frame {
        val raw = frame("oppo-profile")
        val ids = mapOf("opf" to "q3z", "ope" to "q3y", "opb" to "q3v", "opg" to "q40",
            "oph" to "q41", "bpn" to (if(compact) "newPhoto" else "d_v"),
            "t92" to "umb", "alt" to "c7p")
        val nodes = raw.nodes.map { node ->
            val id = ids[node.id.substringAfterLast('/')]?.let { raw.packageName+":id/"+it } ?: node.id
            val n = node.copy(id=id)
            when {
                n.description == "Profile photo" || n.description.startsWith("storyring") -> n.copy(clickable=true)
                compact && n.id.endsWith("/umb") -> n.copy(bounds=TikTokSoundSelection.Bounds(490,490,660,520))
                compact && n.text in listOf("Followers","Likes","Following") ->
                    n.copy(bounds=n.bounds.copy(top=560,bottom=590))
                compact && n.text == "Business Suite" -> n.copy(text="Edit",clickable=true,className="android.widget.Button")
                else -> n
            }
        }
        return raw.copy(nodes=nodes)
    }

    @Test fun story4824OnlyOpensTheDistinctBoundImageAfterItAttaches() {
        for (compact in listOf(false,true)) {
            val f = profile4824(compact)
            val image = f.nodes.single { it.description.startsWith("storyring") }
            val waiting = f.copy(nodes=f.nodes-image)
            val account = "@syntheticshop"
            assertEquals("not_attached",TikTokOwnStorySurface.inspectRing(waiting,account).status)
            assertFalse(TikTokOwnStorySurface.inspectRing(waiting,account).ready)
            val ready = TikTokOwnStorySurface.inspectRing(f,account)
            assertEquals("image",ready.status)
            assertEquals(image,TikTokOwnStorySurface.phoneRing(f,account))
            assertFalse(TikTokOwnStorySurface.isOwnViewer(f))
            assertFalse(TikTokOwnStorySurface.inspectRing(f,"@other").ready)
            val moved = f.copy(nodes=f.nodes-image+image.copy(path=image.path+"1"))
            assertNotEquals(ready,TikTokOwnStorySurface.inspectRing(moved,account))
        }
    }

    @Test fun oppoHeaderHitRegionAllowsOnlyTheNativeStoryImage() {
        val base = profile4824()
        val p = base.packageName + ":id/"
        val rows = base.nodes.map { when (it.id) {
            p+"boq" -> it.copy(id=p+"d9w")
            p+"tc9" -> it.copy(id=p+"uqj")
            else -> it
        } }
        val profile = rows.single { it.id==p+"uqj" }
        val host = profile.copy(id=p+"deq", path=profile.path+"/1", parent=profile.path,
            className="android.widget.FrameLayout", bounds=profile.bounds.copy(bottom=536))
        val layer = host.copy(id="", path=host.path+"/0", parent=host.path, clickable=true)
        val f = base.copy(bounds=profile.bounds, nodes=rows.filterNot { it.path==host.path }+host+layer)
        fun inspect(frame: TikTokSoundSelection.Frame) = TikTokOwnStorySurface.inspectRing(frame,"@syntheticshop")
        val read = inspect(f)
        assertEquals("image",read.status)
        assertEquals(layer,read.headerLayer)
        assertNull(read.point)
        assertEquals(f.nodes.single { it.description.startsWith("storyring") }, read.image)
        assertFalse(TikTokOwnStorySurface.inspectRing(f,"@other").ready)
        for (invalid in listOf(layer.copy(enabled=false),layer.copy(clickLabel="Create"),
            layer.copy(description="Send"),layer.copy(text="Other"),layer.copy(checkable=true),
            layer.copy(id=p+"unknown"),layer.copy(parent="other"),layer.copy(bounds=layer.bounds.copy(left=2)),
            layer.copy(windowId=42),layer.copy(className="android.app.Dialog"))) {
            assertFalse(inspect(f.copy(nodes=f.nodes-layer+invalid)).ready)
        }
        for (invalid in listOf(host.copy(id=p+"other"),host.copy(enabled=false),host.copy(parent="foreign"),
            host.copy(bounds=host.bounds.copy(bottom=650)),host.copy(clickable=true)))
            assertFalse(inspect(f.copy(nodes=f.nodes-host+invalid)).ready)
        for (id in listOf("d9w","uqj","q41","umb","c7p"))
            assertFalse(inspect(f.copy(nodes=f.nodes.filterNot { it.id==p+id })).ready)
        assertFalse(inspect(f.copy(nodes=f.nodes+layer.copy(path="foreign"))).ready)
        assertFalse(inspect(f.copy(nodes=f.nodes+layer.copy(path=layer.path+"/0",clickable=false))).ready)
        assertFalse(inspect(f.copy(nodes=f.nodes.map {
            if(it.description.startsWith("storyring")) it.copy(clickable=false) else it })).ready)
    }

    @Test fun insetNativeRingStillRequiresUnobstructedDistinctImage() {
        val f=profile4824()
        val image=f.nodes.single { it.description.startsWith("storyring") }
        val inset=image.copy(bounds=image.bounds.copy(left=490))
        fun ring(n:TikTokSoundSelection.Node,vararg extra:TikTokSoundSelection.Node)=
            TikTokOwnStorySurface.inspectRing(f.copy(nodes=f.nodes-image+n+extra),"@syntheticshop")
        assertEquals(inset,ring(inset).image)
        assertFalse(ring(inset.copy(clickable=false)).ready)
        assertFalse(ring(inset.copy(bounds=inset.bounds.copy(left=680))).ready)
        assertFalse(ring(inset,inset.copy(path="cover",description="")).ready)
        assertFalse(ring(inset,image.copy(path="cover",description="",bounds=image.bounds.copy(right=489))).ready)
    }

    @Test fun story4824RejectsAmbiguousCoveredOrIncompleteProfiles() {
        for (compact in listOf(false,true)) {
            val f = profile4824(compact)
            val image = f.nodes.single { it.description.startsWith("storyring") }
            fun held(nodes:List<TikTokSoundSelection.Node>) {
                val read = TikTokOwnStorySurface.inspectRing(f.copy(nodes=nodes),"@syntheticshop")
                assertFalse(read.ready)
                assertNull(read.image)
            }
            for (n in f.nodes.filter { it.text in setOf("@syntheticshop","Followers","Business Suite","Edit") ||
                    it.description in setOf("Profile menu","Create a Story","Profile photo") || it == image }) {
                held(f.nodes-n+n.copy(visible=false))
                held(f.nodes-n+n.copy(enabled=false))
                held(f.nodes+n.copy(path="other"))
            }
            held(f.nodes.map { if(it.id.endsWith("/q41")) it.copy(selected=false) else it })
            held(f.nodes-image+image.copy(parent="foreign"))
            held(f.nodes-image+image.copy(clickable=false))
            held(f.nodes+image.copy(path="other",description=""))
            held(f.nodes+image.copy(path="other",description="Send",enabled=false))
            held(f.nodes+image.copy(path="other",description="",editable=true,enabled=false))
            held(f.nodes+image.copy(path="other",description="",windowId=2))
            held(f.nodes+image.copy(path="other",description="",className="android.app.Dialog",clickable=false))
        }
    }

    @Test fun viewerCountAndReadingNextCannotCertifyAnOldOrUnmatchedStory() {
        val f=frame("oppo-story")
        assertTrue(TikTokOwnStorySurface.isOwnViewer(f))
        val next=TikTokOwnStorySurface.nextPoint(f)!!
        assertTrue(next.second in 400..1200)
        assertFalse(TikTokOwnStorySurface.matches(f,listOf("Stamp","UGX 65,000","Synthetic"),
            "Stamp","UGX 65,000","Synthetic","@syntheticshop","@syntheticshop",1000,1000,2000))
        assertNull(TikTokOwnStorySurface.nextPoint(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/tv_viewer_count") })))
        val draft=f.nodes.first().copy(path="draft",editable=true,text="Unsent draft")
        assertNull(TikTokOwnStorySurface.nextPoint(f.copy(nodes=f.nodes+draft)))
        val foreign=f.copy(packageName="other.app")
        assertNull(TikTokOwnStorySurface.nextPoint(foreign))
    }
    @Test fun communitySearchPassesOwnResultsAndSelectsAnotherBoundCreator() {
        val raw=frame("oppo-search-results");val query="synthetic catalogue"
        val second=raw.nodes.last {it.id.endsWith("/bir")}
        val f=raw.copy(nodes=raw.nodes.map {if(it==second)it.copy(text="syntheticothercreator") else it})
        val first=TikTokSearchResultCard.select(f,query)!!
        val other=TikTokSearchResultCard.select(f,query) {it!=first.creator}!!
        val fresh = TikTokSearchResultCard.select(f, query, setOf(co.sanaa.agent.core.ContentHashing.normalize(first.caption)))!!
        assertTrue(fresh.caption != first.caption)
        assertNotEquals(first.creator,other.creator);assertNotEquals(first.control.path,other.control.path)
        assertNull(TikTokSearchResultCard.select(f,query) {false})
        assertNull(TikTokSearchResultCard.select(f,"changed query") {true})
        val creator=f.nodes.single {it.id.endsWith("/bir") && f.inside(it,other.control)}
        assertNull(TikTokSearchResultCard.select(f.copy(nodes=f.nodes-creator),query) {it!=first.creator})
        assertNull(TikTokSearchResultCard.select(frame("oppo-search-results-clipped"),query) {true})
    }
    @Test fun currentSearchBindsEachCompleteCardToItsOwnCaptionAndCreator() {
        val f=frame("oppo-search-results")
        val query="synthetic catalogue"
        assertNotNull(TikTokSearchResultCard.scroll(f,query))
        val captions=f.nodes.filter {it.id.endsWith("/desc") && f.usable(it)}
        assertEquals(2,captions.size)
        for(caption in captions) {
            val control=TikTokSearchResultCard.control(f,query,caption.text)!!
            assertTrue(control.id.endsWith("/vq3") || control.id.endsWith("/vss"))
            assertTrue(f.inside(caption,control))
            assertNull(TikTokSearchResultCard.control(f,"changed query",caption.text))
            assertNull(TikTokSearchResultCard.control(f.copy(nodes=f.nodes.filterNot {
                it.id.endsWith("/bir") && f.inside(it,control) }),query,caption.text))
        }
        assertNull(TikTokSearchResultCard.scroll(f,"changed query"))
        assertNull(TikTokSearchResultCard.scroll(f.copy(packageName="other.app"),query))
        assertNull(TikTokSearchResultCard.scroll(f.copy(nodes=f.nodes+
            f.nodes.single {it.editable}.copy(path="draft",id="caption",text="Unsent draft")),query))
        val clipped=frame("oppo-search-results-clipped")
        assertNotNull(TikTokSearchResultCard.scroll(clipped,query))
        for(caption in clipped.nodes.filter {it.id.endsWith("/desc") && clipped.usable(it)})
            assertNull(TikTokSearchResultCard.control(clipped,query,caption.text))
    }
    @Test fun expandedPhotoRequiresACompleteCaptionAndAnActuallyEmptyFooter() {
        val f=frame("oppo-expanded-photo")
        val proof=TikTokPublicPhotoReader.read(f,true)!!
        assertEquals("syntheticcreator",proof.creator)
        assertTrue(proof.caption.startsWith("Complete synthetic"))
        assertTrue(proof.back!!.id.endsWith("/btw"))
        assertTrue(TikTokPublicPhotoReader.commentsButton(f,true)!!.id.endsWith("/sry"))
        assertNull(TikTokPublicPhotoReader.commentsButton(f,false))
        assertNull(TikTokPublicPhotoReader.read(f,false))
        for(change in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
            {it.copy(text="Owner's unsent comment")},{it.copy(id="caption")},{it.copy(windowId=2)}))
            assertNull(TikTokPublicPhotoReader.read(f.copy(nodes=f.nodes.map {if(it.editable)change(it) else it}),true))
        assertNull(TikTokPublicPhotoReader.read(f.copy(nodes=f.nodes.map {
            if(it.id.endsWith("/ssx"))it.copy(text="Incomplete caption…more") else it}),true))
        assertNull(TikTokPublicPhotoReader.read(f.copy(packageName="other.app"),true))
        val disabled=f.copy(nodes=f.nodes.map {it.copy(clickable=false,enabled=false)})
        assertNull(TikTokPublicPhotoReader.read(disabled,true))
        assertEquals(proof.creator,TikTokPublicPhotoReader.read(disabled,true,allowDisabledMetadata=true)!!.creator)
        assertNull(TikTokPublicPhotoReader.read(disabled,true,allowDisabledMetadata=true)!!.back)
        assertNull(TikTokPublicPhotoReader.read(disabled,true,allowDisabledMetadata=true)!!.commentsControl)
        assertNull(TikTokPublicPhotoReader.commentsButton(disabled,true))
        val disabledEditor=f.copy(nodes=f.nodes.map {if(it.editable)it.copy(enabled=false) else it})
        val metadata=TikTokPublicPhotoReader.read(disabledEditor,true,allowDisabledMetadata=true)!!
        assertNull(metadata.back)
        assertNull(metadata.commentsControl)
    }
    @Test fun separatePhotoComposerRequiresTheExactStagedResponseAndItsWholeNativeFooter() {
        val original=frame("oppo-comment-composer")
        val response="Synthetic public response"
        assertNull(TikTokPhotoCommentComposer.send(original,response))
        val f=original.copy(nodes=original.nodes.map {if(it.editable)it.copy(text=response) else it})
        val send=TikTokPhotoCommentComposer.send(f,response)!!
        assertTrue(send.id.endsWith("/d32"))
        val empty=original.copy(nodes=original.nodes.map { if(it.editable) it.copy(text="") else it })
        assertEquals(send,TikTokPhotoCommentComposer.boundSend(empty,f,response))
        assertNull(TikTokPhotoCommentComposer.boundSend(f,f,response))
        assertNull(TikTokPhotoCommentComposer.boundSend(empty.copy(windowId=2),f,response))
        assertNull(TikTokPhotoCommentComposer.boundSend(empty,f.copy(nodes=f.nodes.map {
            if(it.editable) it.copy(path="replaced-editor") else it
        }),response))
        assertNull(TikTokPhotoCommentComposer.send(f,"Different response"))
        for(id in listOf("m5h","ly5","mp7","el7","wq4","i2u"))
            assertNull(TikTokPhotoCommentComposer.send(f.copy(nodes=f.nodes.filterNot {it.id.endsWith("/"+id)}),response))
        assertNull(TikTokPhotoCommentComposer.send(f.copy(nodes=f.nodes+send.copy(path="duplicate")),response))
        assertNull(TikTokPhotoCommentComposer.send(f.copy(nodes=f.nodes.map {
            if(it.path==send.path)it.copy(parent="unrelated") else it}),response))
        assertNull(TikTokPhotoCommentComposer.send(f.copy(packageName="other.app"),response))
        assertNull(TikTokPhotoCommentComposer.send(f.copy(nodes=f.nodes+
            f.nodes.single {it.editable}.copy(path="extra-editor",id="caption")),response))
    }
}
