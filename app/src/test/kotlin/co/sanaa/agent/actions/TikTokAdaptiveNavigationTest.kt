package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokAdaptiveNavigationTest {
    private fun captured(): TikTokSoundSelection.Frame {
        val doc=javaClass.getResourceAsStream("/tiktok/47.1.4/oppo-owner-profile.xml")!!.use {
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it) }
        val nodes=mutableListOf<TikTokSoundSelection.Node>()
        fun read(e: org.w3c.dom.Element,path: String,parent: String?) {
            val b=Regex("-?[0-9]+").findAll(e.getAttribute("bounds")).map{it.value.toInt()}.toList()
            if(b.size==4) nodes.add(TikTokSoundSelection.Node(path,parent,e.getAttribute("package"),1,
                e.getAttribute("resource-id"),e.getAttribute("class"),e.getAttribute("text"),e.getAttribute("content-desc"),
                TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),enabled=e.getAttribute("enabled")=="true",
                clickable=e.getAttribute("clickable")=="true",selected=e.getAttribute("selected")=="true"))
            (0 until e.childNodes.length).forEach { i -> (e.childNodes.item(i) as? org.w3c.dom.Element)?.let{read(it,"$path/$i",path)} }
        }
        read(doc.documentElement,"0",null)
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private fun label(n: TikTokSoundSelection.Node)=n.text.ifBlank{n.description}.trim()
    private fun changedIds(f: TikTokSoundSelection.Frame)=f.copy(nodes=f.nodes.map { n ->
        if(n.id.isNotBlank()) n.copy(id="${f.packageName}:id/new_${n.path.replace('/','_')}") else n })
    @Test fun NativeProfileAndAccountRemainReadableAfterAllResourceIdsChange() {
        val f=changedIds(captured())
        assertEquals("Profile",label(requireNotNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.PROFILE))))
        assertEquals("Home",label(requireNotNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.HOME))))
        assertEquals("@examplebusiness",TikTokAdaptiveNavigation.ownerHandle(f)?.text)
        assertNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.SEARCH))
    }
    @Test fun DuplicatesWrongPackageWindowAndUnboundNavbarCannotRecover() {
        val f=changedIds(captured());val profile=requireNotNull(TikTokAdaptiveNavigation.target(f,TikTokAdaptiveNavigation.Role.PROFILE))
        val edits=listOf(f.copy(nodes=f.nodes+profile.copy(path="duplicate")),f.copy(packageName="other.app"),
            f.copy(windowId=2),f.copy(nodes=f.nodes.map{if(it==profile)it.copy(parent="unrelated") else it}),
            f.copy(nodes=f.nodes.map{if(it==profile)it.copy(bounds=TikTokSoundSelection.Bounds(576,100,720,210)) else it}),
            f.copy(nodes=f.nodes.map{if(it==profile)it.copy(enabled=false) else it}),
            f.copy(nodes=f.nodes.map{if(it==profile)it.copy(selected=false) else it}))
        edits.forEach{assertNull(TikTokAdaptiveNavigation.target(it,TikTokAdaptiveNavigation.Role.PROFILE));assertNull(TikTokAdaptiveNavigation.ownerHandle(it))}
    }
    @Test fun AnyEditorComposerLoginOrWarningStaysHeld() {
        val f=changedIds(captured());val node=requireNotNull(TikTokAdaptiveNavigation.ownerHandle(f))
        for(text in listOf("", "Post", "Next", "Send", "Discard", "Save draft", "Log in")) {
            val extra=node.copy(path="blocked",text=text,editable=text.isEmpty())
            assertNull(TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes+extra),TikTokAdaptiveNavigation.Role.HOME))
        }
    }
    @Test fun OwnerProofAndUniqueHeaderAreRequiredAndFeedMentionsDoNotBecomeIdentity() {
        val f=changedIds(captured());val h=requireNotNull(TikTokAdaptiveNavigation.ownerHandle(f))
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f.copy(nodes=f.nodes+h.copy(path="ambiguous",text="@otherbusiness"))))
        assertNull(TikTokAdaptiveNavigation.ownerHandle(f.copy(nodes=f.nodes.filterNot{label(it) in setOf("Edit", "Edit profile", "Business Suite")})))
        val feed=f.copy(nodes=f.nodes.map{n -> if(n.clickable && label(n) in setOf("Home","Profile"))n.copy(selected=label(n)=="Home") else n})
        assertNull(TikTokAdaptiveNavigation.ownerHandle(feed))
        assertEquals("@examplebusiness",TikTokAdaptiveNavigation.ownerHandle(f.copy(nodes=f.nodes+h.copy(path="feed_mention",text="@someone",bounds=TikTokSoundSelection.Bounds(30,800,300,850))))?.text)
    }
    @Test fun SearchNeedsSelectedHomeAndUniqueTopControlAndNeverChoosesCaptionSearch() {
        val f=changedIds(captured()).let{f -> f.copy(nodes=f.nodes.map{n -> if(n.clickable && label(n) in setOf("Home","Profile"))n.copy(selected=label(n)=="Home") else n})}
        val template=f.nodes.first{it.id.isNotBlank()}
        val top=template.copy(path="search",id="${f.packageName}:id/changed_search",text="",description="Search",className="android.widget.ImageView",clickable=true,selected=false,bounds=TikTokSoundSelection.Bounds(620,70,690,135))
        val caption=top.copy(path="caption_search",id="${f.packageName}:id/caption_search",bounds=TikTokSoundSelection.Bounds(400,1000,600,1100))
        assertEquals(top,TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes+top+caption),TikTokAdaptiveNavigation.Role.SEARCH))
        assertNull(TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes+top+top.copy(path="duplicate")),TikTokAdaptiveNavigation.Role.SEARCH))
        assertNull(TikTokAdaptiveNavigation.target(f.copy(nodes=f.nodes+caption),TikTokAdaptiveNavigation.Role.SEARCH))
    }
}
