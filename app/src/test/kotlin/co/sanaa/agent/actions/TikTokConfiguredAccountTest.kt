package co.sanaa.agent.actions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class TikTokConfiguredAccountTest {
    private val pkg=TikTokSoundSelection.PACKAGE
    private fun n(path:String,parent:String?,text:String="",description:String="",top:Int=100,bottom:Int=150,
        clickable:Boolean=false,id:String="fixture",selected:Boolean=false)=TikTokSoundSelection.Node(path,parent,pkg,7,
        "$pkg:id/$id","android.widget.TextView",text,description,TikTokSoundSelection.Bounds(0,top,600,bottom),clickable=clickable,selected=selected)
    private fun picker()=TikTokSoundSelection.Frame(pkg,7,TikTokSoundSelection.Bounds(0,0,720,1600),listOf(
        n("0",null,top=0,bottom=1600),n("0/0","0","Switch account",top=600,bottom=650),
        n("0/1","0",top=700,bottom=800,clickable=true),n("0/1/0","0/1","fixture.shop",top=710,bottom=750),
        n("0/2","0",top=800,bottom=900,clickable=true),n("0/2/0","0/2","@personal",top=810,bottom=850),
        n("0/3","0","Add account",top=900,bottom=1000,clickable=true)))
    @Test fun onlyOneExactAlreadySignedInDestinationCanBeSelected() {
        val f=picker();assertEquals("0/1",TikTokConfiguredAccount.picker(f,"@fixture.shop")?.path)
        for(handle in listOf("@missing","fixture.shop","@fixture")) assertNull(TikTokConfiguredAccount.picker(f,handle))
    }
    @Test fun missingLandmarksAmbiguityLoginEditorsAndOversizedRowsFailClosed() {
        val f=picker()
        for(text in listOf("Add account","Switch account")) assertNull(TikTokConfiguredAccount.picker(f.copy(nodes=f.nodes.filterNot {it.text==text}),"@fixture.shop"))
        for(extra in listOf(n("0/4","0","@fixture.shop",clickable=true),n("0/4","0","Password"),n("0/4","0").copy(editable=true)))
            assertNull(TikTokConfiguredAccount.picker(f.copy(nodes=f.nodes+extra),"@fixture.shop"))
        assertNull(TikTokConfiguredAccount.picker(f.copy(nodes=f.nodes.map {if(it.path=="0/1")it.copy(bounds=f.bounds) else it}),"@fixture.shop"))
        assertNull(TikTokConfiguredAccount.picker(f.copy(packageName="other"),"@fixture.shop"))
    }
    @Test fun wholeSheetAndMixedAccountRowsCannotBecomeClickTargets() {
        val f=picker()
        assertNull(TikTokConfiguredAccount.picker(f.copy(nodes=f.nodes.filterNot {it.path=="0/1"}.map {if(it.path=="0/1/0")it.copy(parent="0") else it}),"@fixture.shop"))
        assertNull(TikTokConfiguredAccount.picker(f.copy(nodes=f.nodes+n("0/1/1","0/1","@other",top=750,bottom=790)),"@fixture.shop"))
    }
    @Test fun personalMenuRequiresSelectedProfileOwnerControlsAndUniqueHeader() {
        val f=TikTokSoundSelection.Frame(pkg,7,TikTokSoundSelection.Bounds(0,0,720,1600),listOf(
            n("0",null,top=0,bottom=1600),n("0/0","0",description="Profile menu",top=80,bottom=160,clickable=true),
            n("0/1","0","@personal",top=280,bottom=320,id="t4s"),n("0/2","0","Followers",top=415,bottom=450),
            n("0/3","0","TikTok Studio",top=620,bottom=660),n("0/4","0",description="Profile",top=1490,bottom=1600,clickable=true,id="onj",selected=true)))
        assertEquals("0/0",TikTokConfiguredAccount.menu(f)?.path)
        assertNull(TikTokConfiguredAccount.menu(f.copy(nodes=f.nodes.map {if(it.id.endsWith("/onj"))it.copy(selected=false) else it})))
        assertNull(TikTokConfiguredAccount.menu(f.copy(nodes=f.nodes.filterNot {it.text=="TikTok Studio"})))
        assertNull(TikTokConfiguredAccount.menu(f.copy(nodes=f.nodes+n("0/5","0","@other",top=280,bottom=320))))
    }
    @Test fun matchingAccountNeverOpensSwitcher()=runBlocking {
        var switches=0
        assertEquals("@shop",restoreConfiguredTikTokAccount("@shop",{true},{"@shop"},{switches++;true}));assertEquals(0,switches)
    }
    @Test fun switchIsBoundedAndClickAcknowledgementIsNotAccountProof()=runBlocking {
        var account="@personal";var switches=0
        assertEquals("@shop",restoreConfiguredTikTokAccount("@shop",{true},{account},{switches++;account="@shop";true}));assertEquals(1,switches)
        assertNull(restoreConfiguredTikTokAccount("@shop",{true},{"@personal"},{true}))
    }
    @Test fun absentIdentityOwnerStopOrPermissionChangePreventActionAndSuccess()=runBlocking {
        var clicks=0;var allowed=true
        assertNull(restoreConfiguredTikTokAccount("@shop",{false},{error("Do not inspect")},{clicks++;true}))
        assertNull(restoreConfiguredTikTokAccount("@shop",{true},{null},{clicks++;true}))
        assertNull(restoreConfiguredTikTokAccount("@shop",{allowed},{allowed=false;"@personal"},{clicks++;true}))
        allowed=true
        assertNull(restoreConfiguredTikTokAccount("@shop",{allowed},{"@personal"},{clicks++;allowed=false;true}));assertEquals(1,clicks)
    }
}
