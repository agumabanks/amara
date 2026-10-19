package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupHeaderStructureTest {
    private val root = WhatsAppGroupHeaderStructure.Box(4365, 0, 0, 720, 1600)
    private val header = WhatsAppGroupHeaderStructure.Box(4365, 216, 64, 467, 190)
    private val title = WhatsAppGroupHeaderStructure.Box(4365, 225, 80, 444, 132)
    private val holder = WhatsAppGroupHeaderStructure.Box(4365, 225, 132, 467, 169)
    private fun marker(headers: List<WhatsAppGroupHeaderStructure.Box> = listOf(header),
        titles: List<WhatsAppGroupHeaderStructure.Box> = listOf(title),
        holders: List<WhatsAppGroupHeaderStructure.Box> = listOf(holder),
        pkg: String = "com.whatsapp", composer: Boolean = true, labels: List<String> = emptyList()): String? =
        WhatsAppGroupHeaderStructure.marker(pkg, 4365, root, headers, titles, holders, composer, labels)

    @Test fun capturedHiddenSubtitleProvidesOnlyReturnStructure() {
        val m = requireNotNull(marker())
        assertTrue(m.startsWith("unreadable-subtitle-holder:"))
        val name = "THE GREAT STAHIZA OBs & OGs 1994-date 👩🏼‍🎓"
        val proof = WhatsAppGroupHeaderProof.bind(name, name, true, 4365, "THE GREAT…", m,
            "com.whatsapp", 4365, "THE GREAT…", m, 100)
        assertNotNull(proof)
        assertNull(WhatsAppGroupHeaderProof.bind(name, "THE GREAT OTHER GROUP", true, 4365, "THE GREAT…", m,
            "com.whatsapp", 4365, "THE GREAT…", m, 100))
        assertNull(WhatsAppGroupHeaderProof.bind(name, name, false, 4365, "THE GREAT…", m,
            "com.whatsapp", 4365, "THE GREAT…", m, 100))
    }
    @Test fun duplicateOrMissingHeaderTitleHolderFailClosed() {
        assertNull(marker(headers = listOf(header, header)))
        assertNull(marker(titles = listOf(title, title)))
        assertNull(marker(holders = listOf(holder, holder)))
        assertNull(marker(holders = emptyList()))
    }
    @Test fun foreignWindowPackageOrMissingComposerCannotLocateGroupInfo() {
        assertNull(marker(pkg = "co.sanaa.agent"))
        assertNull(marker(holders = listOf(holder.copy(window = 1))))
        assertNull(marker(composer = false))
    }
    @Test fun holderMustBeUnderSameTitleAndInsideSameHeader() {
        assertNull(marker(holders = listOf(holder.copy(top = 120))))
        assertNull(marker(holders = listOf(holder.copy(left = 224))))
        assertNull(marker(holders = listOf(holder.copy(right = 468))))
        assertNull(marker(holders = listOf(holder.copy(bottom = 132))))
    }
    @Test fun readableStatusOrChangedReturnShapeCannotUseMissingSubtitleProof() {
        assertNull(marker(labels = listOf("Someone")))
        val original = requireNotNull(marker())
        val changed = requireNotNull(marker(holders = listOf(holder.copy(bottom = 170))))
        val name = "THE GREAT STAHIZA OBs & OGs 1994-date 👩🏼‍🎓"
        assertNull(WhatsAppGroupHeaderProof.bind(name, name, true, 4365, "THE GREAT…", original,
            "com.whatsapp", 4365, "THE GREAT…", changed, 100))
    }
}
