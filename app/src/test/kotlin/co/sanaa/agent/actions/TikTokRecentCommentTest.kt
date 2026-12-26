package co.sanaa.agent.actions

import co.sanaa.agent.actions.TikTokSoundSelection.Bounds
import co.sanaa.agent.actions.TikTokSoundSelection.Frame
import co.sanaa.agent.actions.TikTokSoundSelection.Node
import org.junit.Assert.*
import org.junit.Test

class TikTokRecentCommentTest {
    private val p = TikTokSoundSelection.PACKAGE
    private fun observed(): Frame {
        val nodes = mutableListOf<Node>()
        fun add(path:String,id:String,bounds:Bounds,text:String="",description:String="",
                type:String="LinearLayout",click:Boolean=false,edit:Boolean=false) {
            nodes += Node(path,path.substringBeforeLast('/',""),p,7,"$p:id/$id","android.widget.$type",
                text,description,bounds,clickable=click,editable=edit)
        }
        val panel = Bounds(0,370,720,1600)
        val head = Bounds(0,451,720,543)
        val body = Bounds(0,543,720,1600)
        add("0","is3",panel)
        add("0/a","ofm",panel)
        add("0/a/h","eu6",head)
        add("0/a/h/i","eu5",head)
        add("0/a/h/i/c","wv_",Bounds(208,451,429,543),"Comments 12")
        add("0/a/b","eu8",body)
        add("0/a/b/h","is3",body)
        val path = "0/a/b/h/b"
        add(path,"ofm",body)
        add("$path/f","erh",Bounds(0,1468,720,1600))
        add("$path/f/e","erj",Bounds(163,1486,412,1553),"Add comment...",type="EditText",edit=true)
        add("0/x","eqg",Bounds(0,370,697,478),type="RelativeLayout")
        add("0/x/c","c09",Bounds(634,393,697,456),description="Close",type="ImageView",click=true)
        add("$path/r","f9z",Bounds(0,543,720,898))
        add("$path/r/a","title",Bounds(136,561,318,597),"Example",click=true)
        add("$path/r/t","fbx",Bounds(136,602,693,826),"Example response")
        add("$path/r/d","ew9",Bounds(136,831,370,871))
        add("$path/r/d/s","ew6",Bounds(136,834,220,868),"Just now")
        return Frame(p,7,Bounds(0,0,720,1600),nodes)
    }
    private fun change(id:String, transform:(Node)->Node):Frame = observed().let { f ->
        f.copy(nodes=f.nodes.map { if(it.id.endsWith("/$id")) transform(it) else it })
    }
    @Test fun insetSummaryKeepsCloseOnTheOriginalEmptySheet() {
        assertEquals("Close",TikTokCommentSheetReturn.close(observed(),true)?.description)
        assertNull(TikTokCommentSheetReturn.close(observed(),false))
        assertNull(TikTokCommentSheetReturn.close(change("erj") { it.copy(text="draft") },true))
        assertNull(TikTokCommentSheetReturn.close(change("eqg") { it.copy(parent="foreign") },true))
        assertNull(TikTokCommentSheetReturn.close(change("c09") { it.copy(description="Send") },true))
        assertNull(TikTokCommentSheetReturn.close(change("c09") { it.copy(windowId=8) },true))
        assertNull(TikTokCommentSheetReturn.close(change("ofm") { it.copy(id="other") },true))
    }
    private fun author(f:Frame) = TikTokRecentComment.author(f,7,"Example response",true)
    @Test fun exactRecentRowOnlyLocatesAuthorForHandleCheck() {
        assertEquals("Example",author(observed())?.text)
        assertNull(TikTokRecentComment.author(observed(),8,"Example response",true))
        assertNull(TikTokRecentComment.author(observed(),7,"Example response",false))
        assertNull(author(change("fbx") { it.copy(text="Different") }))
        assertNull(author(change("title") { it.copy(parent="another") }))
        assertNull(author(change("title") { it.copy(clickable=false) }))
        assertNull(author(change("ew6") { it.copy(windowId=1) }))
        assertNull(author(change("erj") { it.copy(text="draft") }))
    }
    @Test fun oppoRelativeTimeSuffixStillRequiresAnExactRecentRow() {
        for(value in listOf("1s ago","59s ago","1m ago","2s","Just now"))
            assertNotNull(author(change("ew6") { it.copy(text=value) }))
        for(value in listOf("60s ago","2m ago","1h ago","1s ago Retry","abc1s ago"))
            assertNull(author(change("ew6") { it.copy(text=value) }))
    }
    @Test fun duplicatePendingOldAndDetachedRowsCannotLocateAnAuthor() {
        val f = observed()
        for (id in listOf("fbx","ew6","title")) {
            val node=f.nodes.single { it.id.endsWith("/$id") }
            assertNull(author(f.copy(nodes=f.nodes+node.copy(path=node.path+"2"))))
        }
        for (value in listOf("Sending","1h","2m","Retry","Failed","","Yesterday"))
            assertNull(author(change("ew6") { it.copy(text=value) }))
        assertNull(author(change("fbx") { it.copy(parent="other") }))
    }
}
