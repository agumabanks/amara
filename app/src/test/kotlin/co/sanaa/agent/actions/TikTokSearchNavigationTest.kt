package co.sanaa.agent.actions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokSearchNavigationTest {
    @Test fun staleTabletHighlightAllowsOnlyTheExactHomeRefresh() {
        val pkg=TikTokSoundSelection.PACKAGE
        fun node(path:String,id:String,name:String,box:TikTokSoundSelection.Bounds,selected:Boolean=false,
            klass:String="android.widget.FrameLayout")=TikTokSoundSelection.Node(path,path.substringBeforeLast("/"),
                pkg,42,if(id.startsWith("android:"))id else "$pkg:id/$id",klass,name,"",box,clickable=true,selected=selected)
        val home=node("0/2/0","osc","Home",TikTokSoundSelection.Bounds(0,1151,160,1216))
        val profile=node("0/2/4","ose","Profile",TikTokSoundSelection.Bounds(640,1151,800,1216),true)
        val friends=node("0/2/1","osb","Friends",TikTokSoundSelection.Bounds(160,1151,320,1216))
        val header=node("0/1","v2v","",TikTokSoundSelection.Bounds(0,32,800,109))
        val icon=node("0/1/1","kfv","",TikTokSoundSelection.Bounds(725,33,800,108),klass="android.widget.ImageView")
        val following=node("0/1/2/0","android:id/text1","Following",TikTokSoundSelection.Bounds(331,32,449,109))
        val feed=node("0/1/2/1","android:id/text1","For You",TikTokSoundSelection.Bounds(449,32,551,109),true)
        val all=listOf(home,profile,friends,header,icon,following,feed)
        val f=TikTokSoundSelection.Frame(pkg,42,TikTokSoundSelection.Bounds(0,0,800,1280),all)
        fun permits(nodes:List<TikTokSoundSelection.Node>)=TikTokAdaptiveNavigation.staleTabletHome(f.copy(nodes=nodes))==home
        assertTrue(permits(all))
        for(node in all)assertFalse(permits(all-node))
        assertFalse(permits(all+feed.copy(path="0/5",text="Edit profile")))
        assertFalse(permits(all+feed.copy(path="0/6",editable=true)))
        assertFalse(permits(all-icon+icon.copy(parent="foreign")))
        assertFalse(permits(all-feed+feed.copy(selected=false)))
        assertFalse(permits(all-home+home.copy(selected=true)))
        assertFalse(permits(all+icon))
        assertFalse(permits(all-profile+profile.copy(windowId=52)))
        val comments=node("0/3","exn","",TikTokSoundSelection.Bounds(720,796,800,882),
            klass="android.widget.Button").copy(description="Read or add comments. 25 comments")
        val caption=node("0/4","desc","Market tips",TikTokSoundSelection.Bounds(20,1041,359,1118))
        val video=f.copy(nodes=all+comments+caption)
        fun search(after:TikTokSoundSelection.Frame)=TikTokAdaptiveNavigation.refreshedFeedSearch(video,after)
        assertTrue(search(video.copy())==icon)
        assertTrue(search(f)==null)
        assertTrue(search(video.copy(windowId=43))==null)
        for(item in video.nodes)assertTrue(search(video.copy(nodes=video.nodes-item))==null)
        assertTrue(search(video.copy(nodes=video.nodes-caption+caption.copy(text="Other video")))==null)
        assertTrue(search(video.copy(nodes=video.nodes+caption.copy(path="0/5",editable=true)))==null)
    }

    @Test fun tabletSearchNeedsTheObservedHomeIconAndBoundHeader() {
        val pkg=TikTokSoundSelection.PACKAGE
        val screen=TikTokSoundSelection.Bounds(0,0,800,1216)
        val icon=TikTokSoundSelection.Bounds(725,33,800,108)
        fun accepts(home:Boolean=true,box:TikTokSoundSelection.Bounds=icon,desc:String="") =
            TikTokSocialControls.tabletSearch("$pkg:id/kfv",desc,"android.widget.ImageView",home,screen,box)
        assertTrue(TikTokSocialControls.globalSearch("$pkg:id/kfv",""))
        assertTrue(accepts())
        assertFalse(accepts(false))
        assertFalse(accepts(desc="Search sounds"))
        assertFalse(accepts(box=TikTokSoundSelection.Bounds(725,633,800,708)))
        val old=frame("/tiktok/20261113/oppo-search-header.xml")
        val observed=old.copy(nodes=old.nodes.map { when {
            it.editable -> it.copy(id="$pkg:id/i3_",bounds=TikTokSoundSelection.Bounds(60,40,696,93))
            it.id.endsWith("/btn") -> it.copy(id="$pkg:id/c28",description="",bounds=TikTokSoundSelection.Bounds(7,37,65,95))
            it.id.endsWith("/tv_search_textview") -> it.copy(bounds=TikTokSoundSelection.Bounds(696,37,800,95))
            else -> it
        } },bounds=screen)
        assertTrue(TikTokSearchNavigation.queryInput(observed,listOf(field(observed)))!=null)
        val changed=observed.copy(nodes=observed.nodes.map {if(it.id.endsWith("/c28"))it.copy(parent="foreign") else it})
        assertFalse(TikTokSearchNavigation.publicSearch(changed))
    }

    @Test fun oppo4824OnlyLeavesTheMatchedPublicSearchPair() {
        val old=frame("/tiktok/20261113/oppo-search-header.xml")
        val p=old.packageName+":id/"
        val f=old.copy(nodes=old.nodes.map { when {
            it.editable -> it.copy(id=p+"jen",bounds=TikTokSoundSelection.Bounds(103,77,538,167))
            it.id.endsWith("/btn") -> it.copy(id=p+"dds",description="",bounds=TikTokSoundSelection.Bounds(13,73,112,172))
            it.id.endsWith("/tv_search_textview") -> it.copy(bounds=TikTokSoundSelection.Bounds(538,73,720,172))
            else -> it
        } })
        assertTrue(TikTokSearchNavigation.back(f,listOf(field(f).copy(focused=true)),true)?.id==p+"dds")
        assertTrue(TikTokSearchNavigation.queryInput(f,listOf(field(f)))!=null)
        val landing=f.copy(nodes=f.nodes.map { if(it.id.endsWith("/tv_search_textview"))
            it.copy(clickable=false,className="android.widget.TextView") else it })
        assertTrue(TikTokSearchNavigation.publicSearch(landing))
        assertTrue(TikTokSearchNavigation.queryInput(landing,listOf(field(landing)))==null)
        val icon=f.nodes.single { it.id==p+"dds" }
        for(other in listOf(icon.copy(parent="gone"),icon.copy(id=p+"btn"),icon.copy(clickable=false)))
            assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes-icon+other)))
        assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes+icon.copy(path="send",text="Send"))))
    }

    @Test fun november13OppoSearchRetainsQueryAndUsesItsBoundUnlabelledBack() {
        val f=frame("/tiktok/20261113/oppo-search-header.xml")
        val q=field(f)
        val back=TikTokSearchNavigation.back(f,listOf(q))!!
        assertTrue(back.id.endsWith("/btn"))
        assertTrue(TikTokSearchNavigation.queryInput(f,listOf(q)) != null)
        assertTrue(TikTokSearchNavigation.publicSearch(f))
        assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes.map {
            if(it.path==back.path)it.copy(parent="other-panel") else it })))
        assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes+
            f.nodes.single { it.editable }.copy(path="draft",id="caption",text="Unsent draft"))))
        assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes.filterNot { it.path==back.path })))
    }
    @Test fun oppo4763SearchCannotMasqueradeAsADraftAndHasAnExactHeaderBack() {
        val f=frame("/tiktok/20261101/oppo-search-header.xml")
        assertTrue(TikTokSearchNavigation.publicSearch(f))
        assertTrue(TikTokSearchNavigation.back(f,listOf(field(f)))!!.id.endsWith("/btv"))
        assertTrue(TikTokSearchNavigation.queryInput(f,listOf(field(f)))!=null)
        val back=TikTokSearchNavigation.back(f,listOf(field(f)))!!
        assertFalse(TikTokSearchNavigation.publicSearch(f.copy(nodes=f.nodes.map {
            if(it.path==back.path)it.copy(parent="unrelated") else it})))
    }
    @Test fun changedIdsCanRecoverOnlyWithALabelledBackAndTheCompletePublicHeader() {
        val captured=frame("/tiktok/20261101/oppo-search-header.xml")
        val future=captured.copy(nodes=captured.nodes.map {when {
            it.editable->it.copy(id="com.zhiliaoapp.musically:id/future_query")
            it.id.endsWith("/btv")->it.copy(id="com.zhiliaoapp.musically:id/future_back",description="Back")
            else->it}})
        assertTrue(TikTokSearchNavigation.publicSearch(future))
        assertFalse(TikTokSearchNavigation.publicSearch(future.copy(nodes=future.nodes.map {
            if(it.description=="Back")it.copy(description="") else it})))
        assertFalse(TikTokSearchNavigation.publicSearch(future.copy(nodes=future.nodes.filterNot {it.text=="Search"})))
        val editor=future.nodes.single {it.editable}
        assertFalse(TikTokSearchNavigation.publicSearch(future.copy(nodes=future.nodes+editor.copy(path="draft",id="caption"))))
        for(control in listOf("Post","Next","Send","Discard"))assertFalse(TikTokSearchNavigation.publicSearch(
            future.copy(nodes=future.nodes+editor.copy(path="control",editable=false,text=control))))
    }
    @Test fun queryEntryRequiresThePublicSubmitHeaderAndAllowsAnEmptySearchBox() {
        val landing=frame()
        assertTrue(TikTokSearchNavigation.queryInput(landing,listOf(field(landing))) != null)
        val empty=landing.copy(nodes=landing.nodes.map { if(it.editable) it.copy(text="") else it })
        assertTrue(TikTokSearchNavigation.queryInput(empty,listOf(field(empty))) != null)
        val results=frame("public-search-results.xml")
        assertTrue(TikTokSearchNavigation.queryInput(results,listOf(field(results))) == null)
        val n=landing.nodes.single { it.editable }
        val draft=landing.copy(nodes=landing.nodes+n.copy(path="draft",id="caption",text="Unsent caption"))
        assertTrue(TikTokSearchNavigation.queryInput(draft,listOf(field(landing))) == null)
        assertTrue(TikTokSearchNavigation.queryInput(landing,listOf(field(landing).copy(windowId=-1))) == null)
    }
    private fun frame(name: String="public-search-landing.xml"): TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream(if(name.startsWith("/")) name else "/tiktok/46.9.3/$name")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val window=doc.documentElement.getAttribute("window_id").toInt()
        val rows=doc.getElementsByTagName("node")
        val nodes=(0 until rows.length).map { index ->
            val e=rows.item(index) as Element
            val b=e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"),e.getAttribute("parent"),e.getAttribute("package"),window,
                e.getAttribute("id"),e.getAttribute("class"),e.getAttribute("text"),e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),clickable=e.getAttribute("clickable")=="true",
                editable=e.getAttribute("editable")=="true")
        }
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,window,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun field(f: TikTokSoundSelection.Frame):TikTokSearchNavigation.Field {
        val n=f.nodes.single { it.editable }
        return TikTokSearchNavigation.Field(n.id,n.text,n.description,false,n.packageName,n.windowId,n.bounds)
    }
    @Test fun capturedLandingWithQueryCanReturnWithoutSubmitting() {
        val f=frame();assertTrue(TikTokSearchNavigation.canLeave(f,listOf(field(f))))
    }
    @Test fun capturedResultsKeepQueryAndCanReturnWithAllResultTabs() {
        val f=frame("public-search-results.xml")
        assertTrue(TikTokSearchNavigation.canLeave(f,listOf(field(f))))
        for(tab in listOf("Top","Videos","Users"))
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.filterNot { it.text==tab }),listOf(field(f))))
    }
    @Test fun focusOnPublicQueryDoesNotTurnItIntoAPublicationDraft() {
        val f=frame();assertTrue(TikTokSearchNavigation.canLeave(f,listOf(field(f).copy(focused=true))))
    }
    @Test fun blankStaleOrForeignQueryCannotPass() {
        val f=frame();val q=field(f)
        for(changed in listOf(q.copy(text=""),q.copy(text="stale query"),q.copy(description="caption"),
            q.copy(windowId=q.windowId+1),q.copy(packageName="other.app")))
            assertFalse(TikTokSearchNavigation.canLeave(f,listOf(changed)))
    }
    @Test fun multipleInputsAndDuplicateSearchHeadersCannotPass() {
        val f=frame();val q=field(f);val n=f.nodes.single { it.editable }
        assertFalse(TikTokSearchNavigation.canLeave(f,listOf(q,q)))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+n.copy(path="second",id="caption")),listOf(q)))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+n.copy(path="duplicate")),listOf(q)))
    }
    @Test fun publicationControlsStayHeldEvenWithFocusedSearch() {
        val f=frame();val q=field(f).copy(focused=true);val n=f.nodes.single { it.editable }
        for(label in listOf("Post","Next","Your Story","Save draft","Discard","Send"))
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+n.copy(path="draft",id="",editable=false,text=label)),listOf(q)))
    }
    @Test fun missingHiddenDisabledOrForeignHeaderControlCannotPass() {
        val f=frame();val q=field(f)
        for(id in listOf("/bs5","/tv_search_textview")) {
            assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.filterNot { it.id.endsWith(id) }),listOf(q)))
            for(change in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
                { it.copy(visible=false) },{ it.copy(enabled=false) },{ it.copy(windowId=0) }))
                assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map { if(it.id.endsWith(id)) change(it) else it }),listOf(q)))
        }
    }
    @Test fun sameIdsAtComposerGeometryCannotPass() {
        val f=frame();val q=field(f)
        val moved=TikTokSoundSelection.Bounds(112,1000,538,1081)
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map { if(it.editable) it.copy(bounds=moved) else it }),listOf(q.copy(bounds=moved))))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(packageName="other.app"),listOf(q)))
    }
    @Test fun onlyTheCapturedHeaderBackCanLeavePublicSearch() {
        for(name in listOf("public-search-landing.xml","public-search-results.xml")) {
            val f=frame(name);val back=TikTokSearchNavigation.back(f,listOf(field(f)))!!
            assertTrue(back.id.endsWith("/bs5"))
            assertTrue(back.bounds.right<=field(f).bounds.left)
            assertTrue(back.clickable)
            assertTrue(TikTokSearchNavigation.back(f,listOf(field(f).copy(text="changed")))==null)
        }
    }
    @Test fun unavailableOrAmbiguousBackCannotBeReplacedWithSearchOrDraftControls() {
        val f=frame();val back=TikTokSearchNavigation.back(f,listOf(field(f)))!!
        assertTrue(TikTokSearchNavigation.back(f.copy(nodes=f.nodes+back.copy(path="duplicate")),listOf(field(f)))==null)
        for(change in listOf<(TikTokSoundSelection.Node)->TikTokSoundSelection.Node>(
            { it.copy(enabled=false) },{ it.copy(windowId=it.windowId+1) },{ it.copy(visible=false) },
            { it.copy(bounds=field(f).bounds) }))
            assertTrue(TikTokSearchNavigation.back(f.copy(nodes=f.nodes.map { if(it.path==back.path) change(it) else it }),listOf(field(f)))==null)
    }
    @Test fun nestedResultsReturnCanProgressToFreshLandingWithoutCallingItProfileReady() {
        val before=frame("public-search-results.xml")
        val landing=frame().copy(nodes=frame().nodes.map { if(it.editable) it.copy(text="Another retained public query") else it })
        assertTrue(TikTokSearchNavigation.changedPublicQuery(listOf(field(before)),landing,listOf(field(landing))))
        assertFalse(TikTokSearchNavigation.changedPublicQuery(listOf(field(landing)),landing,listOf(field(landing))))
        val draft=landing.copy(nodes=landing.nodes+landing.nodes.single { it.editable }.copy(path="draft",id="caption",text="Unsent post"))
        assertFalse(TikTokSearchNavigation.changedPublicQuery(listOf(field(before)),draft,listOf(field(landing))))
    }
    @Test fun emptyObservedSearchCanReturnThroughItsHeaderButNeverSubmitOrLeaveAnExtraEditor() {
        val landing=frame().copy(nodes=frame().nodes.map { if(it.editable) it.copy(text="") else it })
        assertTrue(TikTokSearchNavigation.back(landing,listOf(field(landing)),allowEmptyQuery=true)!=null)
        assertFalse(TikTokSearchNavigation.canLeave(landing,listOf(field(landing))))
        val extra=landing.copy(nodes=landing.nodes+landing.nodes.single { it.editable }.copy(path="draft",id="caption"))
        assertTrue(TikTokSearchNavigation.back(extra,listOf(field(landing)),allowEmptyQuery=true)==null)
    }

    @Test fun currentOppoHeaderCanReturnAndEnterSearchWithExactAncestry() {
        val f=frame("/tiktok/20261019/oppo-search-header.xml")
        assertTrue(TikTokSearchNavigation.queryInput(f,listOf(field(f))) != null)
        assertTrue(TikTokSearchNavigation.back(f,listOf(field(f)))!!.id.endsWith("/bsa"))
        val back=TikTokSearchNavigation.back(f,listOf(field(f)))!!
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes.map {
            if(it.path==back.path)it.copy(parent="unbound") else it }),listOf(field(f))))
    }

    @Test fun usersSectionBelowResultsDoesNotConflictWithTheHeaderTab() {
        val f=frame("public-search-results.xml")
        val user=f.nodes.single { it.text=="Users" }
        val section=user.copy(path="body-users",bounds=TikTokSoundSelection.Bounds(20,923,120,952))
        assertTrue(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+section),listOf(field(f))))
        assertFalse(TikTokSearchNavigation.canLeave(f.copy(nodes=f.nodes+user.copy(path="duplicate-header")),listOf(field(f))))
    }

}
