package co.sanaa.agent.core.work

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PublicationObservationTest {
    private fun item(key:String, kind:WorkKind = WorkKind.WA_BROADCAST, payload: JSONObject = JSONObject()) =
        WorkItem(key,Domain.WHATSAPP,kind,payload,1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=10)

    @Test fun galleryRenewalsAndMissingOriginalBelongToOneSlotAndNeverExportContent() {
        val scope="33:44"
        val id="group_private"
        val key="wa-group-status:v3:180:12:aaa"
        val payload=JSONObject().put("group_id",id).put("group_target","secret name")
            .put("shop_scope",scope).put("group_status_video",true).put("caption","secret text")
        val missing=PublicationObservation.missingOriginal(scope,id,key)
        val work=item(key,payload=payload)
        val first=PublicationObservation.fields(work)!!
        val retry=PublicationObservation.fields(work.copy(dedupeKey="$key:gallery:2",attempt=1))!!
        assertEquals(first.getString("opportunity_ref"),retry.getString("opportunity_ref"))
        assertEquals(first.getString("opportunity_ref"),missing.getString("opportunity_ref"))
        assertEquals(1,retry.getInt("attempt"))
        for (value in listOf(scope,id,"secret",key)) assertFalse(first.toString().contains(value))
        payload.put("group_id","different")
        assertNotEquals(first.getString("opportunity_ref"),PublicationObservation.fields(work)!!.getString("opportunity_ref"))
    }

    @Test fun renewedInstagramWorkNeverInheritsTheOriginalFeedDeadline() {
        val p=JSONObject().put("instagram_account","@private").put("shop_scope","1:2")
            .put("scheduled_at",1797700000000L)
        val post=item("instagram:abc",WorkKind.INSTAGRAM_PUBLISH,p)
        val fields=PublicationObservation.fields(post)!!
        assertFalse(fields.has("scheduled_at"))
        assertEquals(fields.getString("opportunity_ref"),
            PublicationObservation.fields(post.copy(dedupeKey="instagram:abc:preparation:544:retry:777"))!!.getString("opportunity_ref"))
        assertFalse(PublicationObservation.fields(post.copy(kind=WorkKind.TIKTOK_STORY_PUBLISH))!!.has("scheduled_at"))
        assertNull(PublicationObservation.fields(post.copy(payload=p.put("detect_account_only",true))))
    }

    @Test fun separateReadOnlyChecksFromRealProposalsAndKeepUnknownTimesMissing() {
        val group=JSONObject().put("group_id","g")
        val chat=item("wa-group-period:999:"+"a".repeat(64),payload=group)
        assertFalse(PublicationObservation.fields(chat)!!.has("scheduled_at"))
        val due=1797700000000L
        assertEquals(due,PublicationObservation.fields(chat.copy(dedupeKey="wa-group-period:$due:"+"a".repeat(64)))!!.getLong("scheduled_at"))
        assertEquals(due,PublicationObservation.fields(item("tiktok-due-$due",WorkKind.TIKTOK_POST_PUBLISH))!!.getLong("scheduled_at"))
        assertNull(PublicationObservation.fields(chat.copy(payload=group.put("recovery_check",true))))
        assertNull(PublicationObservation.fields(item("inbound",WorkKind.WA_REPLY_INBOUND)))
        assertNull(PublicationObservation.fields(item("preview",WorkKind.TIKTOK_POST_PUBLISH,JSONObject().put("prepare_only",true))))
    }

    @Test fun repeatHoldsAreBoundedButAChangedReasonIsObservedImmediately() {
        val emitted=mutableListOf<String>()
        val journal=PublicationHoldJournal { _, f -> emitted.add(f.getString("reason")) }
        val fields=PublicationObservation.missingOriginal("1:2","g","k")
        journal.record("k",fields,0)
        journal.record("k",fields,899999)
        journal.record("k",fields,900000)
        journal.record("k",fields.put("reason","SHOP_CHANGED"),900001)
        assertEquals(listOf("NO_ELIGIBLE_ORIGINAL","NO_ELIGIBLE_ORIGINAL","SHOP_CHANGED"),emitted)
    }
}
