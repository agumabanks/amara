package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokShareSheetReturnTest {
    private val packageName = TikTokSoundSelection.PACKAGE
    private fun captured(): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/tiktok/46.9.3/share-sheet.xml")!!.use {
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

    @Test fun capturedSheetSelectsOnlyItsCloseControl() {
        val close = TikTokShareSheetReturn.close(captured())!!
        assertEquals("$packageName:id/m0k", close.id)
        assertEquals(TikTokSoundSelection.Bounds(607, 787, 706, 886), close.bounds)
    }

    @Test fun wrongSheetOrMissingTitleIsHeld() {
        val frame = captured()
        for (id in listOf("g1z", "tv_title", "uv5", "m0k")) {
            assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.filterNot { it.id == "$packageName:id/$id" })))
        }
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.text == "Send to") it.copy(text = "Publish") else it
        })))
    }

    @Test fun duplicateCloseOrRecipientMasqueradingAsCloseIsHeld() {
        val frame = captured(); val close = TikTokShareSheetReturn.close(frame)!!
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes + close.copy(path = close.path + "duplicate"))))
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.id == close.id) it.copy(description = "Repost") else it
        })))
    }

    @Test fun hiddenDisabledForeignOrMovedCloseIsHeld() {
        val frame = captured(); val close = TikTokShareSheetReturn.close(frame)!!
        for (bad in listOf(close.copy(visible = false), close.copy(enabled = false),
            close.copy(packageName = "other.app"), close.copy(windowId = 2),
            close.copy(bounds = TikTokSoundSelection.Bounds(20, 1149, 164, 1338)))) {
            assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.map { if (it.id == close.id) bad else it })))
        }
        assertNull(TikTokShareSheetReturn.close(frame.copy(packageName = "other.app")))
    }

    @Test fun warningsSecurityPromptsAndDraftsAreHeld() {
        val frame = captured(); val sample = frame.nodes.first()
        for (label in listOf("Account warning", "You're posting too fast", "CAPTCHA", "Verification code", "Sign in to your account")) {
            assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes + sample.copy(path = "warning", text = label))))
        }
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes + sample.copy(path = "draft", editable = true, text = "Unsent caption"))))
    }

    @Test fun missingReadOnlyShareOptionsOrDifferentHeaderParentIsHeld() {
        val frame = captured()
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.filterNot { it.text == "Copy link" })))
        assertNull(TikTokShareSheetReturn.close(frame.copy(nodes = frame.nodes.map {
            if (it.id == "$packageName:id/m0k") it.copy(parent = "other") else it
        })))
    }
}
