package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokCommentSheetReturnTest {
    private val packageName = TikTokSoundSelection.PACKAGE
    private fun captured(resource: String = "expanded-comments.xml"): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream(if(resource.startsWith("/")) resource else "/tiktok/46.9.3/$resource")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val nodes = mutableListOf<TikTokSoundSelection.Node>()
        fun visit(e: Element, path: String, parent: String?) {
            val b = Regex("-?\\d+").findAll(e.getAttribute("bounds")).map { it.value.toInt() }.toList()
            nodes += TikTokSoundSelection.Node(path, parent, e.getAttribute("package"), 1,
                e.getAttribute("resource-id"), e.getAttribute("class"), e.getAttribute("text"),
                e.getAttribute("content-desc"), TikTokSoundSelection.Bounds(b[0], b[1], b[2], b[3]),
                enabled = e.getAttribute("enabled") == "true", clickable = e.getAttribute("clickable") == "true",
                editable = e.getAttribute("class").endsWith("EditText"))
            val children = (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>()
            children.forEachIndexed { i, child -> visit(child, "$path/$i", path) }
        }
        visit(doc.getElementsByTagName("node").item(0) as Element, "0", null)
        return TikTokSoundSelection.Frame(packageName, 1, nodes.first().bounds, nodes)
    }

    @Test fun onlyTheInertProfileGridCanShareTheCommentEditorId() {
        val id = "com.zhiliaoapp.musically:id/lg4"
        assertTrue(TikTokCommentSheetReturn.isOwnerGridContainer(id, "android.widget.FrameLayout", false, false))
        assertFalse(TikTokCommentSheetReturn.isOwnerGridContainer(id, "android.widget.EditText", false, false))
        assertFalse(TikTokCommentSheetReturn.isOwnerGridContainer(id, "android.widget.FrameLayout", false, true))
        assertFalse(TikTokCommentSheetReturn.isOwnerGridContainer(id, "android.widget.FrameLayout", true, false))
        assertFalse(TikTokCommentSheetReturn.isOwnerGridContainer("other", "android.widget.FrameLayout", false, false))
    }

    @Test fun capturedEmptyCommentsReaderSelectsOnlyClose() {
        val close = TikTokCommentSheetReturn.close(captured(), placeholderShown = true)!!
        assertEquals("$packageName:id/zcr", close.id)
        assertEquals(TikTokSoundSelection.Bounds(612, 432, 711, 531), close.bounds)
    }

    @Test fun textThatLooksLikePlaceholderRequiresNativeHintProof() {
        assertNull(TikTokCommentSheetReturn.close(captured(), placeholderShown = false))
        val blank = captured().copy(nodes = captured().nodes.map {
            if (it.editable) it.copy(text = "") else it
        })
        assertNotNull(TikTokCommentSheetReturn.close(blank, placeholderShown = false))
    }

    @Test fun realDraftOrExtraEditorIsNeverDiscarded() {
        val frame = captured()
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.editable) it.copy(text = "My unsent reply") else it
        }), true))
        val editor = frame.nodes.single { it.editable }
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes + editor.copy(path = "another_editor")), true))
    }

    @Test fun missingPanelContextOrWrongCloseParentIsHeld() {
        val frame = captured()
        for (id in listOf("zd6", "zd3", "ejj", "zcw", "user_name", "lf3", "zcr")) {
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.filterNot { it.id == "$packageName:id/$id" }), true))
        }
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.id == "$packageName:id/zcr") it.copy(parent = "other") else it
        }), true))
    }

    @Test fun duplicateCloseMovedControlOrForeignWindowIsHeld() {
        val frame = captured(); val close = TikTokCommentSheetReturn.close(frame, true)!!
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes + close.copy(path = close.path + "duplicate")), true))
        for (bad in listOf(close.copy(visible = false), close.copy(enabled = false),
            close.copy(windowId = 2), close.copy(packageName = "other.app"),
            close.copy(bounds = TikTokSoundSelection.Bounds(576, 1490, 720, 1544)), close.copy(description = "Share"))) {
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map { if (it.id == close.id) bad else it }), true))
        }
        assertNull(TikTokCommentSheetReturn.close(frame.copy(packageName = "other.app"), true))
    }

    @Test fun warningsAndSecurityAreNotDismissed() {
        val frame = captured(); val sample = frame.nodes.first()
        for (label in listOf("Account warning", "You're posting too fast", "CAPTCHA", "Verification code", "Sign in to your account")) {
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes + sample.copy(path = "warning", text = label)), true))
        }
    }
    @Test fun capturedLongCaptionWrappersBindToTheSameReader() {
        val frame = captured("expanded-comments-wrapped.xml")
        val close = TikTokCommentSheetReturn.close(frame, true)!!
        assertEquals("$packageName:id/zcr", close.id)
        assertEquals(TikTokSoundSelection.Bounds(612, 432, 711, 531), close.bounds)
    }
    @Test fun wrappedEditorStillRequiresHintAndNeverDiscardsDraft() {
        val frame = captured("expanded-comments-wrapped.xml")
        assertNull(TikTokCommentSheetReturn.close(frame, false))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.editable) it.copy(text = "Unsent typed reply") else it
        }), true))
    }
    @Test fun foreignWrapperOrMovedFooterIsHeld() {
        val frame = captured("expanded-comments-wrapped.xml")
        for (id in listOf("n6m", "zcs")) {
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map {
                if (it.id == "$packageName:id/$id") it.copy(parent = "foreign_panel") else it
            }), true))
        }
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.id == "$packageName:id/zcs") it.copy(bounds = TikTokSoundSelection.Bounds(0, 0, 720, 1544)) else it
        }), true))
    }

    @Test fun captured4714ReaderRequiresEmptyHintAndTheExactNewClose() {
        val raw=org.json.JSONObject(javaClass.getResourceAsStream("/tiktok/47.1.4/expanded-comments-native.json")!!.bufferedReader().use{it.readText()})
        val values=raw.getJSONArray("nodes")
        val nodes=(0 until values.length()).map { index ->
            val n=values.getJSONObject(index)
            TikTokSoundSelection.Node(n.getString("path"),n.optString("parent").takeIf{it.isNotBlank()},n.getString("package"),1,
                n.getString("id"),n.getString("class"),n.getString("text"),n.getString("description"),
                TikTokSoundSelection.Bounds(n.getInt("left"),n.getInt("top"),n.getInt("right"),n.getInt("bottom")),
                clickable=n.getBoolean("clickable"),editable=n.getBoolean("editable"))
        }
        val frame=TikTokSoundSelection.Frame(packageName,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
        assertEquals("$packageName:id/zj7",TikTokCommentSheetReturn.close(frame,true)!!.id)
        assertNull(TikTokCommentSheetReturn.close(frame,false))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes=nodes.map{if(it.editable)it.copy(text="My unsent comment") else it}),true))
        val editor=nodes.single{it.editable}
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes=nodes+editor.copy(path="duplicate")),true))
        for(id in listOf("zjl","zji","n98","zj8","ekf","zjb","lho","zj7"))
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes=nodes.filterNot{it.id=="$packageName:id/$id"}),true))
        val close=TikTokCommentSheetReturn.close(frame,true)!!
        for(bad in listOf(close.copy(windowId=2),close.copy(packageName="other.app"),close.copy(parent="other"),
            close.copy(bounds=TikTokSoundSelection.Bounds(600,1490,720,1590)),close.copy(description="Send")))
            assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes=nodes.map{if(it.path==close.path)bad else it}),true))
    }

    @Test fun currentOppoReaderBindsCaptionCreatorEmptyInputAndAccessibleClose() {
        val f=captured("/tiktok/20261019/oppo-expanded-comments.xml")
        assertEquals("$packageName:id/zgh",TikTokCommentSheetReturn.close(f,true)!!.id)
        val content=TikTokExpandedReaderEvidence.read(f,true)!!
        assertEquals("Observed creator",content.creator)
        assertTrue(content.caption.startsWith("A complete public catalogue caption"))
        assertEquals(2,content.comments.size)
        assertNull(TikTokCommentSheetReturn.close(f,false))
        assertNull(TikTokExpandedReaderEvidence.read(f.copy(nodes=f.nodes.map {
            if(it.editable)it.copy(text="An unsent owner reply") else it }),true))
        for(id in listOf("zgw","zgt","n75","zgi","ekd","zgm","lg4","zgh"))
            assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.filterNot { it.id=="$packageName:id/$id" }),true))
        assertNull(TikTokCommentSheetReturn.close(f.copy(nodes=f.nodes.map {
            if(it.id=="$packageName:id/zgh")it.copy(description="Share") else it }),true))
    }

    @Test fun publishedCaptionInCapturedReaderRequiresNativeEmptyHintAndExactFullCaption() {
        for(resource in listOf("expanded-comments.xml","/tiktok/20261019/oppo-expanded-comments.xml")) {
            val frame=captured(resource)
            val caption=TikTokExpandedReaderEvidence.read(frame,true)!!.caption
            assertTrue(TikTokPublicationChecks.matches(frame,caption,true))
            assertFalse(TikTokPublicationChecks.matches(frame,caption,false))
            assertFalse(TikTokPublicationChecks.matches(frame,"Different public caption",true))
            assertFalse(TikTokPublicationChecks.matches(frame.copy(nodes=frame.nodes.map {
                if(it.editable)it.copy(text="My unsent owner reply") else it }),caption,true))
        }
    }


    @Test fun feedCommentsCloseRequiresTheObservedHeaderAndEmptyEditor() {
        fun node(
            id: String,
            path: String,
            bounds: TikTokSoundSelection.Bounds,
            className: String,
            text: String = "",
            description: String = "",
            clickable: Boolean = false,
            editable: Boolean = false,
        ) = TikTokSoundSelection.Node(
            path, path.substringBeforeLast('/'), packageName, 1, "$packageName:id/$id", className,
            text, description, bounds, clickable = clickable, editable = editable,
        )

        val editor = node("el7", "0/0/1/0", TikTokSoundSelection.Bounds(96, 1147, 618, 1188),
            "android.widget.EditText", "Add comment...", clickable = true, editable = true)
        val close = node("btm", "0/0/0/1", TikTokSoundSelection.Bounds(757, 509, 784, 536),
            "android.widget.ImageView", description = "Close", clickable = true)
        val nodes = listOf(
            node("od1", "0/0", TikTokSoundSelection.Bounds(0, 493, 800, 1216), "android.widget.LinearLayout"),
            node("ens", "0/0/0", TikTokSoundSelection.Bounds(0, 493, 800, 552), "android.widget.FrameLayout"),
            node("wqo", "0/0/0/0", TikTokSoundSelection.Bounds(303, 493, 448, 552), "android.widget.TextView", "\u200e11 comments"),
            node("od1", "0/0/1", TikTokSoundSelection.Bounds(0, 552, 800, 1216), "android.widget.LinearLayout"),
            editor,
            close,
        )
        val frame = TikTokSoundSelection.Frame(packageName, 1, TikTokSoundSelection.Bounds(0, 0, 800, 1216), nodes)

        assertEquals(close, TikTokCommentSheetReturn.close(frame, true))
        assertNull(TikTokCommentSheetReturn.close(frame, false))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = nodes - editor + editor.copy(text = "Unsent comment")), true))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = nodes + editor.copy(path = "0/another_editor")), true))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = nodes - close + close.copy(path = "0/1")), true))
        assertNull(TikTokCommentSheetReturn.close(frame.copy(nodes = nodes - close + close.copy(windowId = 2)), true))
    }
}
