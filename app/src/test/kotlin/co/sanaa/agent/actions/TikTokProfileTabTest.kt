package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test

class TikTokProfileTabTest {
    @Test fun reusedHomeIdCannotCompeteWithTheCurrentProfileLabel() {
        val oldHome=tab("com.zhiliaoapp.musically:id/oph").copy(label="Home")
        val oldProfile=tab("com.zhiliaoapp.musically:id/opj")
        assertEquals(1,TikTokProfileTab.index(listOf(oldHome,oldProfile)))
        assertEquals(0,TikTokProfileTab.index(listOf(tab("com.zhiliaoapp.musically:id/oph"))))
    }
    private fun tab(id: String = "com.zhiliaoapp.musically:id/oms", clickable: Boolean = true,
        inWindow: Boolean = true) = TikTokProfileTab.Control(id, "Profile", true, true, clickable, inWindow)
    @Test fun nonClickableLabelDoesNotConsumeTheTabSelection() {
        assertEquals(1, TikTokProfileTab.index(listOf(tab("", false), tab())))
    }
    @Test fun duplicateOrOutsideWindowControlsCannotBeSelected() {
        assertNull(TikTokProfileTab.index(listOf(tab(), tab())))
        assertNull(TikTokProfileTab.index(listOf(tab(inWindow = false))))
        assertNull(TikTokProfileTab.index(listOf(tab(clickable = false))))
    }
    @Test fun captured4714OwnerProfileHasSelectedBoundTabAndSeparateNameAndHandle() {
        val doc=javaClass.getResourceAsStream("/tiktok/47.1.4/oppo-owner-profile.xml")!!.use {
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val nodes=doc.getElementsByTagName("node")
        val all=(0 until nodes.length).map{nodes.item(it) as org.w3c.dom.Element}
        val controls=all.map { n -> ControlFrom(n) }
        val chosen=requireNotNull(TikTokProfileTab.index(controls))
        assertEquals("com.zhiliaoapp.musically:id/opj",controls[chosen].id)
        assertEquals("true",all[chosen].getAttribute("selected"))
        val labels=all.map{it.getAttribute("text").ifBlank{it.getAttribute("content-desc")}}
        assertEquals("@examplebusiness",co.sanaa.agent.core.social.TikTokProfileIdentity.handle(labels,
            all.filter{it.getAttribute("resource-id").endsWith("/t6f")}.map{it.getAttribute("text")}))
        assertEquals(listOf("Example Business"),all.filter{it.getAttribute("resource-id").substringAfter(":id/") in TikTokSocialControls.ids("profile_name")}.map{it.getAttribute("text")})
        assertNull(TikTokProfileTab.index(controls+controls[chosen]))
        assertNull(co.sanaa.agent.core.social.TikTokProfileIdentity.handle(listOf("Followers"),listOf("@examplebusiness")))
    }
    private fun ControlFrom(n: org.w3c.dom.Element)=TikTokProfileTab.Control(n.getAttribute("resource-id"),
        n.getAttribute("text").ifBlank{n.getAttribute("content-desc")},true,n.getAttribute("enabled")=="true",
        n.getAttribute("clickable")=="true",n.getAttribute("package")=="com.zhiliaoapp.musically")
}
