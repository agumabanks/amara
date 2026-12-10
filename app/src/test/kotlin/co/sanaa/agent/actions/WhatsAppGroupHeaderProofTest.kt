package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupHeaderProofTest {
    private val name = "THE GREAT STAHIZA OBs & OGs 1994-date 👩🏼‍🎓"
    private fun bind(full: String = name, group: Boolean = true, pkg: String = "com.whatsapp", window: Int = 12,
        header: String = "THE GREAT…", status: String = "You, 393 others") =
        WhatsAppGroupHeaderProof.bind(name, full, group, 12, "THE GREAT…", "You, 393 others", pkg, window, header, status, 1000)

    @Test fun fullGroupInfoNameBindsOnlyTheReturnedConversation() {
        val proof = requireNotNull(bind())
        assertTrue(proof.matches(name, "com.whatsapp", 12, "THE GREAT…", "You, 393 others", 1001))
        assertFalse(proof.matches(name, "com.whatsapp", 12, "THE GREAT…", "You, 393 others", 31000))
        assertFalse(proof.matches(name, "com.whatsapp", 13, "THE GREAT…", "You, 393 others", 1001))
        assertFalse(proof.matches(name, "com.whatsapp", 12, "THE GREAT…", "You, 394 others", 1001))
        assertFalse(proof.matches("THE GREAT OTHER GROUP", "com.whatsapp", 12, "THE GREAT…", "You, 393 others", 1001))
    }

    @Test fun recreatedConversationWindowIsBoundToItsReturnedIdOnly() {
        val proof=requireNotNull(bind(window=13))
        assertTrue(proof.matches(name, "com.whatsapp", 13, "THE GREAT…", "You, 393 others", 1001))
        assertFalse(proof.matches(name, "com.whatsapp", 12, "THE GREAT…", "You, 393 others", 1001))
    }

    @Test fun prefixesAndChangedSurfacesCannotBecomeIdentityProof() {
        assertNull(bind(full = "THE GREAT…"))
        assertNull(bind(full = "THE GREAT OTHER GROUP"))
        assertNull(bind(group = false))
        assertNull(bind(pkg = "other.app"))
        assertNull(bind(window = -1))
        assertNull(bind(header = "THE GREAT OTHER…"))
        assertNull(bind(status = "Different participants"))
        assertFalse(WhatsAppGroupHeaderProof.canInspect("THE…", name))
        assertFalse(WhatsAppGroupHeaderProof.canInspect("THE GREAT…", "THE GREAT…"))
    }
}
