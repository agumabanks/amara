package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokCurrentCommentSheetReturnTest {
    private fun captured():TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/20261031/current-comments-native.json")!!.bufferedReader().use{it.readText()})
        val values=raw.getJSONArray("nodes")
        val nodes=(0 until values.length()).map { index ->
            val n=values.getJSONObject(index)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf{it.isNotBlank()},n.getString("package"),1,
                n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),
                TikTokSoundSelection.Bounds(n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),editable=n.getBoolean("editable"))
        }
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    @Test fun currentEmptyPanelReturnsItsObservedClose() {
        val f=captured()
        assertEquals("${f.packageName}:id/bs_",TikTokCommentSheetReturn.close(f,true)!!.id)
        assertNull(TikTokCommentSheetReturn.close(f,false))
        assertNotNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.map { if(it.editable)it.copy(text="") else it }),false))
    }
    @Test fun typedCommentAndAdditionalEditorStayUntouched() {
        val f=captured();val editor=f.nodes.single { it.editable }
        assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.map { if(it.editable)it.copy(text="Unsent reply") else it }),true))
        assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes+editor.copy(path="extra")),true))
    }
    @Test fun closeMustBelongToTheSameCommentPanelAndHeader() {
        val f=captured();val close=TikTokCommentSheetReturn.close(f,true)!!
        for(bad in listOf(close.copy(parent="other"),close.copy(windowId=2),close.copy(packageName="other.app"),
            close.copy(description="Send"),close.copy(visible=false),close.copy(enabled=false),
            close.copy(bounds=TikTokSoundSelection.Bounds(600,1400,700,1500)))) {
            assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.map { if(it.path==close.path)bad else it }),true))
        }
        for(id in listOf("wla","ejk")) assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.filterNot { it.id.endsWith("/$id") }),true))
        assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes+close.copy(path="duplicate")),true))
    }
}
