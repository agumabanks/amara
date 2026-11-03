package co.sanaa.agent.actions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class WhatsAppFinalComposerAwaitTest {
    private fun captured(): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/whatsapp/oppo/status-media-preview.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val window = doc.documentElement.getAttribute("window_id").toInt()
        val rows = doc.getElementsByTagName("node")
        val nodes = (0 until rows.length).map { i ->
            val e = rows.item(i) as Element
            val b = e.getAttribute("bounds").split(',').map(String::toInt)
            TikTokSoundSelection.Node(e.getAttribute("path"), e.getAttribute("parent"),
                e.getAttribute("package"), window, e.getAttribute("id"), e.getAttribute("class"),
                e.getAttribute("text"), e.getAttribute("description"),
                TikTokSoundSelection.Bounds(b[0], b[1], b[2], b[3]),
                clickable = e.getAttribute("clickable") == "true", editable = e.getAttribute("editable") == "true")
        }
        return TikTokSoundSelection.Frame("com.whatsapp", window, TikTokSoundSelection.Bounds(0, 0, 720, 1600), nodes)
    }

    @Test fun readyPreviewRebindsAfterTransientLossWithoutAnyAdvanceOrSend()=runBlocking {
        val f=captured();var reads=0;var waits=0
        val result=WhatsAppFinalComposerAwait.read(capture={reads++;if(reads<4)null else "live-native-root" to f},
            permitted={true},settle={waits++})
        assertNotNull(result);assertEquals("live-native-root",result!!.surface)
        assertEquals(f.windowId,result.frame.windowId);assertEquals("com.whatsapp:id/send",result.composer.send.id)
        assertEquals(4,reads);assertEquals(3,waits)
    }
    @Test fun missingOrMalformedPreviewTimesOutWithoutTouchingAnything()=runBlocking {
        var waits=0
        assertNull(WhatsAppFinalComposerAwait.read<String>(capture={null},permitted={true},settle={waits++}))
        assertEquals(12,waits)
        val malformed=captured().let {f ->f.copy(nodes=f.nodes.filterNot {it.id=="com.whatsapp:id/recipient_chips"})}
        assertNull(WhatsAppFinalComposerAwait.read(capture={"root" to malformed},permitted={true},settle={}))
    }
    @Test fun permissionLossOrReadableForeignWindowStopsObservation()=runBlocking {
        var allowed=true;var reads=0
        assertNull(WhatsAppFinalComposerAwait.read<String>(capture={reads++;null},permitted={allowed},settle={allowed=false}))
        assertEquals(1,reads)
        var waits=0
        assertNull(WhatsAppFinalComposerAwait.read(capture={"root" to captured().copy(packageName="other.app")},permitted={true},settle={waits++}))
        assertEquals(0,waits)
    }
    @Test fun groupRebindRequiresItsExactSingleRecipientAndTheReturnedFrameOwnsTheRoot()=runBlocking {
        val f=captured().let {f ->f.copy(nodes=f.nodes.map {if(it.text.startsWith("Status ("))it.copy(text="Example Group") else it})}
        val right=WhatsAppFinalComposerAwait.read(capture={73 to f},target="Example Group",permitted={true},settle={})
        assertEquals(73,right!!.surface)
        assertNull(WhatsAppFinalComposerAwait.read(capture={73 to f},target="Other Group",permitted={true},settle={}))
        val n=f.nodes.single {it.text=="Example Group"}
        assertNull(WhatsAppFinalComposerAwait.read(capture={73 to f.copy(nodes=f.nodes+n.copy(path=n.path+"duplicate",text="Other Group"))},target="Example Group",permitted={true},settle={}))
    }
}
