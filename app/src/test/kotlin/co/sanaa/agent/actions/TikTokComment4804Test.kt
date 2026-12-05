package co.sanaa.agent.actions

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TikTokComment4804Test {
    private fun captured(name:String):TikTokSoundSelection.Frame {
        val raw=JSONObject(javaClass.getResourceAsStream("/tiktok/48.0.4/$name.json")!!.bufferedReader().use {it.readText()})
        val a=raw.getJSONArray("nodes")
        val nodes=(0 until a.length()).map { i -> val n=a.getJSONObject(i)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf(String::isNotBlank),
                n.getString("package"),1,n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),
                TikTokSoundSelection.Bounds(n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),editable=n.getBoolean("editable")) }
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,800,1280),nodes)
    }
    @Test fun capturedComposerBindsSendToExactStagedTextAndOriginalEditor() {
        val empty=captured("comment-composer-empty")
        val staged=captured("comment-composer-staged")
        assertTrue(TikTokPhotoCommentComposer.canLeaveEmpty(empty,true))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(staged,true))
        assertEquals("${TikTokSoundSelection.PACKAGE}:id/d9a",TikTokPhotoCommentComposer.boundSend(empty,staged,"Example response")?.id)
        assertNull(TikTokPhotoCommentComposer.boundSend(empty,staged,"Different response"))
        assertNull(TikTokPhotoCommentComposer.boundSend(empty,staged.copy(windowId=2),"Example response"))
        assertNull(TikTokPhotoCommentComposer.boundSend(empty,staged.copy(nodes=staged.nodes.map {
            if(it.editable)it.copy(path="other-editor") else it }),"Example response"))
        assertNull(TikTokPhotoCommentComposer.send(staged.copy(nodes=staged.nodes.map {
            if(it.id.endsWith("/d9a"))it.copy(parent="unrelated") else it }),"Example response"))
        assertFalse(TikTokPhotoCommentComposer.canLeaveEmpty(empty.copy(nodes=empty.nodes.filterNot {it.description=="Stickers"}),true))
    }
    @Test fun currentCommentPanelClosesOnlyWithEmptyEditorAndBoundHeader() {
        val empty=captured("comment-composer-empty")
        assertEquals("${TikTokSoundSelection.PACKAGE}:id/c09",TikTokCommentSheetReturn.close(empty,true)?.id)
        assertNull(TikTokCommentSheetReturn.close(captured("comment-composer-staged"),true))
        assertNull(TikTokCommentSheetReturn.close(empty.copy(nodes=empty.nodes.map {
            if(it.description=="Close")it.copy(parent="foreign") else it }),true))
        assertNull(TikTokCommentSheetReturn.close(empty.copy(nodes=empty.nodes.map {
            if(it.editable)it.copy(text="Add comment...") else it }),false))
    }
    @Test fun firstCommentButtonRetainsExactIdentityAndRole() {
        assertTrue(TikTokCommentEntryChoice.observedCommentButton("${TikTokSoundSelection.PACKAGE}:id/ex0",
            "android.widget.Button","Read or add comments. Add 1st comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("${TikTokSoundSelection.PACKAGE}:id/ex0",
            "android.widget.Button","Read or add comments. Add 2nd comments"))
    }
}
