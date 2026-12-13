package co.sanaa.agent.actions

import co.sanaa.agent.core.*
import co.sanaa.agent.core.work.RecentGroupReceiptRecovery
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WhatsAppGroupReceiptTest {
    private val zone = ZoneId.of("Africa/Kampala")
    private val start = Instant.parse("2026-12-12T07:53:59Z").toEpochMilli()
    private val end = start + 99_000
    private val now = end + 4_000
    private val box = TikTokSoundSelection.Bounds(0, 0, 720, 1400)
    private fun node(path: String, id: String, text: String = "", description: String = "") =
        TikTokSoundSelection.Node(path, path.substringBeforeLast('/', "").ifEmpty { null },
            "com.whatsapp", 1, if (id == "list") "android:id/list" else "com.whatsapp:id/$id",
            "android.view.View", text, description, box)
    private val nodes = listOf(node("h", "conversation_contact_name", "Market "), node("l", "list"),
        node("l/r", "conversation_row_image"), node("l/r/m", "main_layout"),
        node("l/r/m/i", "image"), node("l/r/m/c", "caption", "Full caption"),
        node("l/r/m/w", "date_wrapper"), node("l/r/m/w/d", "date", "10:54"),
        node("l/r/m/w/s", "status", description = "Sent"))
    private fun read(rows: List<TikTokSoundSelection.Node>) = WhatsAppGroupReceipt.read(
        TikTokSoundSelection.Frame("com.whatsapp", 1, box, rows), "Market", "Full caption", start, end, now, zone)

    @Test fun exactGroupPhotoRequiresOutgoingMarkerAndMinuteOnOneRow() {
        assertNotNull(read(nodes))
        for (i in nodes.indices) assertNull(read(nodes - nodes[i]))
        assertNull(read(nodes + nodes[5].copy(path = "other")))
        assertNull(read(nodes.dropLast(1) + nodes.last().copy(description = "Pending")))
        assertNull(read(nodes.dropLast(1) + nodes.last().copy(parent = "foreign")))
        assertNull(read(nodes.drop(1) + nodes.first().copy(text = "Market 2")))
        assertNull(read(nodes.dropLast(1) + nodes.last().copy(windowId = 2)))
        assertNull(read(nodes.dropLast(1) + nodes.last().copy(path = "other/s")))
        assertNull(read(nodes + node("search", "search_view_edit_text")))
    }
    @Test fun attemptMinuteMayCrossABoundaryButCannotProveAnOlderDay() {
        fun valid(value: String, time: Long = now) = WhatsAppGroupReceipt.minuteMatches(value, start, end, time, zone)
        assertTrue(valid("10:53"))
        assertTrue(valid("10:54"))
        assertTrue(valid("10:55"))
        assertFalse(valid("10:52"))
        assertFalse(valid("10:56"))
        assertFalse(valid("10:54", end - 1))
        assertFalse(valid("10:54", start + 86_400_000))
        assertFalse(valid("10:54", start + 14_400_001))
    }
    @Test fun tabletWallpaperMenuRetainsEveryGroupAndSearchCheck() {
        val titles=listOf("Add members","Group info","Group media","Search","Mute notifications","Wallpaper","More")
        assertTrue(WhatsAppGroupReceipt.groupMenu(titles,false))
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles,true))
        for (index in titles.indices) {
            assertFalse(WhatsAppGroupReceipt.groupMenu(titles.toMutableList().apply { set(index,"Contact info") },false))
        }
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles.reversed(),false))
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles+"Search",false))
    }
    @Test fun onlyKnownGroupMenuCanBeDismissed() {
        val titles = listOf("Add members", "Group info", "Group media", "Search", "Unmute notifications", "Chat theme", "More")
        assertTrue(WhatsAppGroupReceipt.groupMenu(titles, false))
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles, true))
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles + "Search", false))
        assertFalse(WhatsAppGroupReceipt.groupMenu(titles - "Group info", false))
    }
    @Test fun noLateProofForOtherGroupShopMediaCaptionOrRepeatedCreative() {
        val digest = "a".repeat(64)
        val key = "wa-group-period:10:" + ContentHashing.hash("one:Market")
        val effect = SideEffectTransaction(key, CapabilityIds.BROADCAST_GROUP_WHATSAPP, "Market",
            ContentHashing.hash("Full caption\nphoto-sha256:$digest"), null, SideEffectState.UNCERTAIN, start, end, "")
        val p = JSONObject().put("group_id", "one").put("group_target", "Market").put("shop_scope", "shop")
            .put("message", "Full caption")
        fun valid(tx: SideEffectTransaction = effect, count: Int = 1, photo: String = digest) =
            RecentGroupReceiptRecovery.matches(tx, "one", "Market", "shop", p, photo, count)
        assertTrue(valid())
        assertFalse(valid(count = 2))
        assertFalse(valid(photo = "b".repeat(64)))
        assertFalse(valid(effect.copy(state = SideEffectState.ACTING)))
        assertFalse(valid(effect.copy(target = "Other")))
        assertFalse(valid(effect.copy(idempotencyKey = "legacy")))
        for (field in listOf("shop_scope", "group_id", "group_target", "message")) {
            val previous = p.getString(field)
            p.put(field, "different")
            assertFalse(valid())
            p.put(field, previous)
        }
    }
    @Test fun truncatedTitleNeedsTheSameFreshGroupInfoProofAndSubtitle() {
        val group="Market day sales"
        val proof=WhatsAppGroupHeaderProof.bind(group,group,true,1,"Market…","45 participants",
            "com.whatsapp",1,"Market…","45 participants",1000)!!
        val rows=nodes.drop(1)+listOf(node("h","conversation_contact"),
            node("h/t","conversation_contact_name","Market…"),node("h/s","conversation_contact_status","45 participants"))
        fun result(items:List<TikTokSoundSelection.Node> = rows,target:String=group,
            token:WhatsAppGroupHeaderProof?=proof,at:Long=1001)=WhatsAppGroupReceipt.read(
                TikTokSoundSelection.Frame("com.whatsapp",1,box,items),target,"Full caption",start,end,now,zone,token,at)
        assertNotNull(result())
        assertNull(result(target="Market day sellers"))
        assertNull(result(token=null))
        assertNull(result(at=31000))
        assertNull(result(rows.dropLast(1)+rows.last().copy(text="46 participants")))
        assertNull(result(rows.dropLast(1)+rows.last().copy(path="other")))
        assertNull(result(rows+node("s","search_view_edit_text")))
        assertNull(result(rows+node("second","list")))
    }

    @Test fun onlyChatPaneCanProveReceiptWhenDirectoryAlsoShowsCaptions() {
        val host=node("d","conversation_list_view_host").copy(bounds=TikTokSoundSelection.Bounds(0,20,280,1300))
        val directory=node("d/l","list").copy(bounds=TikTokSoundSelection.Bounds(0,80,280,1200))
        val rows=nodes.map { n -> n.copy(bounds=if(n==nodes.first()) TikTokSoundSelection.Bounds(340,20,600,90)
            else TikTokSoundSelection.Bounds(280,100,720,1300)) }+listOf(host,directory)
        assertNotNull(read(rows))
        assertNull(read(rows.map { if(it.id.endsWith("conversation_row_image"))it.copy(parent="d/l") else it }))
        assertNull(read(rows-host))
    }

    @Test fun delayedPollCannotSkipOneLookupAndExistingAdsNeverWaitForANewUpload() {
        val live=WhatsAppReceiptBudget(false)
        assertFalse(live.locate(5000,5,false,true))
        assertFalse(live.locate(32000,11,true,true))
        assertFalse(live.locate(33000,12,false,false))
        assertTrue(live.locate(35000,13,false,true))
        assertFalse(live.locate(55000,60,false,true))
        val previous=WhatsAppReceiptBudget(true)
        assertFalse(previous.locate(1500,2,true,true))
        assertFalse(previous.locate(2000,3,false,false))
        assertTrue(previous.locate(2500,4,false,true))
        assertFalse(previous.locate(5000,5,false,true))
    }

    @Test fun changingSubtitleCannotLoopGroupInfo() {
        val budget=WhatsAppReceiptBudget(true)
        assertTrue(budget.renew(0))
        assertFalse(budget.renew(2000))
        assertTrue(budget.renew(8000))
        assertFalse(budget.renew(11000))
        assertTrue(budget.renew(17000))
        assertFalse(budget.renew(30000))
    }

    @Test fun groupMinuteCanUseAndroidTwelveHourClockWithoutAcceptingOtherHalfOfDay() {
        for(label in listOf("10:54 AM","10:54\u202fam","10:54\u00a0am"))
            assertNotNull(read(nodes.map { if(it.id.endsWith("/date")) it.copy(text=label) else it }))
        for(label in listOf("10:54 pm","10:52 am","Yesterday 10:54 AM"))
            assertFalse(WhatsAppGroupReceipt.minuteMatches(label,start,end,now,zone))
    }
}
