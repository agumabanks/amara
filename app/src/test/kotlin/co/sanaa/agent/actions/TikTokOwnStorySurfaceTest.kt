package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class TikTokOwnStorySurfaceTest {
    @Test fun missingViewerRefreshIsBoundedAndStopsEarlyAfterOpening() {
        assertEquals(listOf(3,6,9),(0..80).filter { TikTokOwnStorySurface.refreshMissingViewer(it,false) })
        assertEquals(listOf(3),(0..80).filter { TikTokOwnStorySurface.refreshMissingViewer(it,true) })
    }
    @Test fun lateUploadRecheckReservesTimeForProof() {
        assertEquals(22000L,TikTokOwnStorySurface.delayedRecheck(9000,29000))
        assertEquals(8000L,TikTokOwnStorySurface.delayedRecheck(40000,49000))
        assertEquals(3000L,TikTokOwnStorySurface.delayedRecheck(30000,57000))
        assertEquals(1000L,TikTokOwnStorySurface.delayedRecheck(49000,80000))
    }
    private fun captured(file:String): TikTokSoundSelection.Frame {
        val doc = javaClass.getResourceAsStream("/tiktok/46.9.3/$file.xml")!!.use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it)
        }
        val elements = doc.getElementsByTagName("node")
        fun path(e: Element): String = (e.parentNode as? Element)?.takeIf { it.tagName == "node" }
            ?.let { path(it) + "/" + e.getAttribute("index") } ?: "0"
        val nodes = (0 until elements.length).map { i ->
            val e = elements.item(i) as Element
            val b = Regex("-?\\d+").findAll(e.getAttribute("bounds")).map { it.value.toInt() }.toList()
            TikTokSoundSelection.Node(path(e), path(e).substringBeforeLast('/',"").takeIf { it.isNotBlank() }, e.getAttribute("package"), 1,
                e.getAttribute("resource-id"), e.getAttribute("class"), e.getAttribute("text"),
                e.getAttribute("content-desc"), TikTokSoundSelection.Bounds(b[0],b[1],b[2],b[3]),
                enabled=e.getAttribute("enabled")=="true", clickable=e.getAttribute("clickable")=="true",
                selected=e.getAttribute("selected")=="true",editable=e.getAttribute("class").endsWith("EditText"))
        }
        return TikTokSoundSelection.Frame(TikTokSoundSelection.PACKAGE,1,TikTokSoundSelection.Bounds(0,0,720,1600),nodes)
    }
    private val text=listOf("SANAA MEDIA","Rubber Stamp","UGX 65,000")
    private fun fresh(age:String="Just now")=captured("own-story").let { f -> f.copy(nodes=f.nodes.map {
        if(it.id.endsWith("/tv_post_time")) it.copy(text=age) else it
    }) }
    private fun match(f:TikTokSoundSelection.Frame=fresh(),lines:List<String> = text,account:String="@sanaamedia",
                      observed:String="@sanaamedia",accountAt:Long=1000,attempt:Long=1000,now:Long=1500)=
        TikTokOwnStorySurface.matches(f,lines,"Rubber Stamp","UGX 65,000","Sanaa Media",account,observed,accountAt,attempt,now)
    @Test fun nativeOwnReaderHasVisualArtworkWithoutCaptionOrHandle() {
        val f=captured("own-story")
        assertTrue(TikTokOwnStorySurface.isOwnViewer(f))
        assertFalse(match(f)) // the actual captured Story is five hours old
        assertTrue(match())
        assertTrue(TikTokOwnStorySurface.sameArtworkObservation(fresh(),fresh()))
        assertFalse(TikTokOwnStorySurface.sameArtworkObservation(fresh(),f))
        assertFalse(TikTokOwnStorySurface.sameArtworkObservation(fresh(),fresh().copy(windowId=2)))
    }
    @Test fun originalAccountAndRecentTimestampAreRequired() {
        assertFalse(match(observed="@other"))
        assertFalse(match(accountAt=1,now=61002))
        assertFalse(match(attempt=0))
        assertFalse(match(f=fresh("2h ago")))
        assertFalse(match(f=fresh("1m ago")))
        assertTrue(match(f=fresh("1m ago"),attempt=1000,accountAt=60500,now=61500))
        assertFalse(match(f=fresh("5s ago"),now=30500))
    }
    @Test fun ageIsCheckedBeforeReadingArtworkAndAgainAfterwards() {
        for (age in listOf("· 15m ago", "· 2h ago", "Yesterday", "1m ago", "55s ago"))
            assertFalse(TikTokOwnStorySurface.freshSlide(fresh(age), 1000, 3000))
        assertTrue(TikTokOwnStorySurface.freshSlide(fresh("· 2s ago"), 1000, 3000))
        assertTrue(TikTokOwnStorySurface.freshSlide(fresh("· 1m ago"), 1000, 65000))
        assertFalse(TikTokOwnStorySurface.freshSlide(fresh(), 1000, 122000))
        assertTrue(match(lines=listOf("Sanaa Media","Rubber Stamp","65,000/=")))
        assertFalse(match(lines=listOf("Sanaa Media","Rubber Stamp","165,000/=")))
    }
    @Test fun exactHeadlinePriceBrandAndOwnerControlsMustMatch() {
        assertFalse(match(lines=listOf("Sanaa Media","Rubber Stamp","UGX 650,000")))
        assertFalse(match(lines=listOf("Sanaa Media","Business Cards","UGX 65,000")))
        assertFalse(match(lines=listOf("Other Shop","Rubber Stamp","UGX 65,000")))
        assertFalse(match(f=fresh().let { it.copy(nodes=it.nodes.filterNot { n->n.id.endsWith("/tv_viewer_count") }) }))
        assertFalse(match(f=fresh().copy(packageName="other.app")))
        assertFalse(match(f=fresh().let { it.copy(nodes=it.nodes+it.nodes.first().copy(text="Post",editable=true)) }))
    }
    @Test fun compact4814HeaderRequiresAllOwnerControlsAndAccount() {
        val original = captured("own-story-profile")
        val prefix = TikTokSoundSelection.PACKAGE + ":id/"
        val base = original.nodes.single { it.description == "Profile photo" }
            .copy(className = "android.widget.Button", clickable = true)
        val nodes = original.nodes.filterNot { it.description in setOf("Profile menu", "Edit profile") ||
            it.text in setOf("Edit", "Business Suite") }.map {
            when {
                it.description == "Profile photo" -> base.copy(id = prefix + "by_")
                it.text == "@sanaamedia" -> it.copy(id = prefix + "tgm", clickable = true, className = base.className)
                it.id.endsWith("/oms") -> it.copy(id = prefix + "ose")
                else -> it
            }
        } + base.copy(path = "menu", id = "", description = "Profile menu") +
            base.copy(path = "edit", id = "", description = "", text = "Edit")
        val compact = original.copy(nodes = nodes)
        assertNotNull(TikTokOwnStorySurface.openPoint(compact, "@sanaamedia"))
        assertNull(TikTokOwnStorySurface.openPoint(compact, "@other"))
        for (path in listOf("menu", "edit")) {
            assertNull(TikTokOwnStorySurface.openPoint(compact.copy(nodes = nodes.filterNot { it.path == path }), "@sanaamedia"))
        }
    }
    @Test fun lateStoryRingOnlyAllowsOneReadOnExactProfileAfterOlderSlide() {
        val profile=captured("own-story-profile")
        fun allowed(f:TikTokSoundSelection.Frame=profile,account:String="@sanaamedia",opened:Boolean=true,
            fresh:Boolean=false,reopened:Boolean=false,count:Int=1,accountAge:Long=9000,dispatchAge:Long=43000)=
            TikTokOwnStorySurface.canRecheckRing(f,account,opened,fresh,reopened,count,accountAge,dispatchAge)
        assertTrue(allowed())
        assertFalse(allowed(account="@other"))
        assertFalse(allowed(f=captured("own-story")))
        assertFalse(allowed(opened=false))
        assertFalse(allowed(reopened=true))
        assertFalse(allowed(fresh=true))
        assertFalse(allowed(count=0))
        assertFalse(allowed(count=24))
        assertFalse(allowed(accountAge=51_000))
        assertFalse(allowed(dispatchAge=111_000))
        assertFalse(allowed(f=profile.copy(nodes=profile.nodes.filterNot { it.description.startsWith("storyring") })))
    }
    @Test fun currentProfileAliasesKeepTheSameBoundOpeningPoint() {
        val f=captured("own-story-profile")
        val updated=f.copy(nodes=f.nodes.map { node -> node.copy(id=node.id.replace("/oms","/opj").replace("/bni","/bnr")) })
        assertEquals(TikTokOwnStorySurface.openPoint(f,"@sanaamedia"),TikTokOwnStorySurface.openPoint(updated,"@sanaamedia"))
    }
    @Test fun capturedProfilePointAvoidsCreateStoryAndRequiresAccountAndExistingRing() {
        val f=captured("own-story-profile")
        val point=TikTokOwnStorySurface.openPoint(f,"@sanaamedia")
        assertNotNull(point)
        val create=f.nodes.single { it.description=="Create a Story" }
        assertFalse(create.bounds.contains(point!!.first,point.second))
        assertNull(TikTokOwnStorySurface.openPoint(f,"@other"))
        assertNull(TikTokOwnStorySurface.openPoint(f.copy(nodes=f.nodes.filterNot { it.description.startsWith("storyring") }),"@sanaamedia"))
    }
    @Test fun phoneBusinessProfileRequiresBothHandleAndSuiteAndAvoidsCreate() {
        val f = captured("own-story-profile")
        val prefix = TikTokSoundSelection.PACKAGE + ":id/"
        val phone = f.copy(nodes = f.nodes.map {
            when {
                it.description == "Profile photo" -> it.copy(id = prefix + "bw8", className = "android.widget.Button", clickable = true)
                it.text == "@sanaamedia" -> it.copy(id = prefix + "taw")
                it.text == "Business Suite" -> it.copy(id = prefix + "aqz")
                it.id.endsWith("/oms") -> it.copy(id = prefix + "osg")
                else -> it
            }
        })
        val point = requireNotNull(TikTokOwnStorySurface.openPoint(phone, "@sanaamedia"))
        assertFalse(phone.nodes.single { it.description == "Create a Story" }.bounds.contains(point.first, point.second))
        assertNull(TikTokOwnStorySurface.openPoint(phone, "@other"))
        val photo = phone.nodes.single { it.id == prefix + "bw8" }
        val original = phone.nodes.single { it.description.startsWith("storyring") }
        val ring = original.copy(path = photo.path + "/ring", parent = photo.path,
            clickable = true, className = "android.widget.ImageView")
        fun select(child: TikTokSoundSelection.Node) = TikTokOwnStorySurface.phoneRing(
            phone.copy(nodes = phone.nodes - original + child), "@sanaamedia")
        assertEquals(ring, select(ring))
        assertNull(select(ring.copy(parent = "foreign")))
        assertNull(select(ring.copy(description = "Create a Story")))
        assertNull(select(ring.copy(clickable = false)))
        for (control in listOf("taw", "aqz", "bw8")) {
            assertNull(TikTokOwnStorySurface.openPoint(phone.copy(nodes = phone.nodes.filterNot { it.id == prefix + control }), "@sanaamedia"))
        }
    }

    @Test fun secondsAndNonbreakingSpacesStillRequireDispatchAgeAgreement() {
        assertTrue(TikTokOwnStorySurface.freshSlide(fresh("· 33 seconds ago"),1000,34000))
        assertTrue(TikTokOwnStorySurface.freshSlide(fresh("·\u00a01m\u00a0ago"),1000,65000))
        for(text in listOf("· 33 seconds ago","10 minutes ago","15s ago extra","61 seconds ago"))
            assertFalse(TikTokOwnStorySurface.freshSlide(fresh(text),1000,3000))
    }

    @Test fun abbreviatedAgeNeedsMatchingOwnerAndArtwork() {
        val slide=fresh("· 15\u202fsecs ago")
        assertTrue(match(slide,now=16000))
        assertFalse(match(slide,now=2000))
        assertFalse(match(slide,lines=listOf("Rubber Stamp"),now=16000))
        assertFalse(match(slide,observed="@other",now=16000))
        assertFalse(match(fresh("1 min ago"),now=16000))
    }

    @Test fun olderOrConflictingViewerCannotProvideEvidenceOrReceiveAnAdvanceUnderAnOverlay() {
        assertFalse(match(fresh("8s ago"),attempt=1000,now=2000))
        assertFalse(match(accountAt=900))
        val f = fresh()
        val title = f.nodes.single { it.id.endsWith("/title") }
        val foreign = f.copy(nodes=f.nodes-title+title.copy(text="@someone_else"))
        assertFalse(match(foreign))
        val point = requireNotNull(TikTokOwnStorySurface.nextPoint(f))
        val overlay = title.copy(path="overlay",id="",text="",clickable=true,
            bounds=TikTokSoundSelection.Bounds(point.first-20,point.second-20,point.first+20,point.second+20))
        assertNull(TikTokOwnStorySurface.nextPoint(f.copy(nodes=f.nodes+overlay)))
        for (label in listOf("Post","Upload failed","Story could not be posted","Retry")) {
            val warning = f.copy(nodes=f.nodes+overlay.copy(description=label,enabled=false))
            assertFalse(match(warning))
            assertNull(TikTokOwnStorySurface.nextPoint(warning))
        }
    }

    @Test fun priceCannotMatchOnlyPartOfAnAmount() {
        for (price in listOf("UGX 65,000,000","UGX 65,000.99","UGX 65,000,50"))
            assertFalse(match(lines=listOf("Sanaa Media","Rubber Stamp",price)))
        assertFalse(TikTokOwnStorySurface.matchesArtwork(
            listOf("Sanaa Media","Rubber Stamp","1,165,000/="),"Rubber Stamp","UGX 165,000","Sanaa Media"))
        assertTrue(match(lines=listOf("Sanaa Media","Rubber Stamp","UGX 65,000.")))
    }
}
