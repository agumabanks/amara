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
    @Test fun siblingHeaderAbovePanelKeepsTheSameBoundCloseAndProtectsDrafts() {
        fun siblingHeader(frame: TikTokSoundSelection.Frame): TikTokSoundSelection.Frame {
            val header = frame.nodes.single { it.id.endsWith("/eu5") }
            val wrapper = requireNotNull(frame.parent(header))
            val panel = requireNotNull(frame.parent(wrapper))
            assertTrue(panel.id.endsWith("/ofm"))
            val newPath = panel.parent + "/comments-header"
            fun moved(path: String?): String? = path?.let {
                if (it == header.path || it.startsWith(header.path + "/")) newPath + it.removePrefix(header.path) else it
            }
            return frame.copy(nodes = frame.nodes.map { node ->
                when {
                    node.path == panel.path -> node.copy(bounds = node.bounds.copy(top = header.bounds.bottom))
                    node.path == header.path -> node.copy(path = newPath, parent = panel.parent)
                    node.path.startsWith(header.path + "/") -> node.copy(path = moved(node.path)!!, parent = moved(node.parent))
                    else -> node
                }
            })
        }
        val empty = siblingHeader(captured("comment-composer-empty"))
        assertEquals("${TikTokSoundSelection.PACKAGE}:id/c09", TikTokCommentSheetReturn.close(empty, true)?.id)
        val header = empty.nodes.single { it.id.endsWith("/eu5") }
        val body = empty.nodes.single { it.id.endsWith("/ofm") && it.parent == header.parent }
        assertNull(TikTokCommentSheetReturn.close(empty.copy(nodes = empty.nodes + body.copy(path = body.path + "/duplicate")), true))
        assertNull(TikTokCommentSheetReturn.close(siblingHeader(captured("comment-composer-staged")), true))
        assertNull(TikTokCommentSheetReturn.close(empty.copy(nodes = empty.nodes.map {
            if (it.description == "Close") it.copy(parent = "foreign") else it
        }), true))
        assertNull(TikTokCommentSheetReturn.close(empty.copy(nodes = empty.nodes.map {
            if (it.id.endsWith("/eu5")) it.copy(parent = "foreign") else it
        }), true))
    }

    @Test fun formattedCountAndDirectHeaderCloseStillRequireUniqueEmptyReader() {
        val original = captured("comment-composer-empty")
        val header = original.nodes.single { it.id.endsWith("/eu5") }
        val reader = original.copy(nodes = original.nodes.map {
            when {
                it.text == "Comments 0" -> it.copy(text = "\u200eComments\u202f1.2K")
                it.description == "Close" -> it.copy(path = header.path + "/close", parent = header.path)
                else -> it
            }
        })
        assertEquals("Close", TikTokCommentSheetReturn.close(reader, true)?.description)
        for (invalid in listOf("Comments", "Comments 1 share", "Comments -1")) {
            assertNull(TikTokCommentSheetReturn.close(reader.copy(nodes = reader.nodes.map {
                if (it.text.contains("1.2K")) it.copy(text = invalid) else it
            }), true))
        }
        val editor = reader.nodes.single { it.editable }
        assertNull(TikTokCommentSheetReturn.close(reader.copy(nodes = reader.nodes +
            editor.copy(path = "other", enabled = false, text = "draft")), true))
        assertNull(TikTokCommentSheetReturn.close(reader.copy(nodes = reader.nodes.map {
            if (it.description == "Close") it.copy(text = "Send") else it
        }), true))
    }

    @Test fun wrappedHeaderCanSitDirectlyAboveItsSiblingBody() {
        val frame = captured("comment-composer-empty")
        val header = frame.nodes.single { it.id.endsWith("/eu5") }
        val wrapper = requireNotNull(frame.parent(header))
        val parent = requireNotNull(frame.parent(wrapper))
        val body = frame.nodes.single { it.id.endsWith("/ofm") && it.path != parent.path }
        val adjacent = frame.copy(nodes = frame.nodes.map {
            when (it.path) {
                parent.path -> it.copy(id = "")
                body.path -> it.copy(parent = parent.path, path = parent.path + "/body")
                else -> it
            }
        })
        assertEquals("Close", TikTokCommentSheetReturn.close(adjacent, true)?.description)
        assertNull(TikTokCommentSheetReturn.close(adjacent.copy(nodes = adjacent.nodes.map {
            if (it.path == wrapper.path) it.copy(id = "unknown") else it
        }), true))
    }

    @Test fun firstCommentButtonRetainsExactIdentityAndRole() {
        assertTrue(TikTokCommentEntryChoice.observedCommentButton("${TikTokSoundSelection.PACKAGE}:id/ex0",
            "android.widget.Button","Read or add comments. Add 1st comments"))
        assertFalse(TikTokCommentEntryChoice.observedCommentButton("${TikTokSoundSelection.PACKAGE}:id/ex0",
            "android.widget.Button","Read or add comments. Add 2nd comments"))
    }
}
