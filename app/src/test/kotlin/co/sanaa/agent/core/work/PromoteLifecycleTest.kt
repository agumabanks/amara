package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.TerminalShopIdentity
import co.sanaa.agent.core.promote.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class PromoteLifecycleTest {
    private lateinit var context: Context
    private val shop=TerminalShopIdentity(1,2,"Example shop",Long.MAX_VALUE,"signed")
    @Before fun reset() {
        context=ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_work_queue.db");context.deleteDatabase("amara_promote.db");context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
    }
    private fun campaign()=PromoteCampaign("private-boost","Private item","private-listing",
        startsAtMillis=System.currentTimeMillis()-10*60_000L,durationMillis=3*3_600_000L,targetAdCount=6,
        targets=listOf(PromoteTarget(PromoteDestination.TIKTOK,"@example_shop","device",19*60_000L)),
        shopScope=shop.scope,startOnActivation=true)
    @Test fun approvedStatusBindingSurvivesReopenAndLegacyReadsDoNotRewriteStoredOffers() {
        val offer=UploadedOffer("00000000-0000-0000-0000-000000000001","a".repeat(64),"b".repeat(64),
            "video/mp4","Public offer",0,statusDigest="b".repeat(64))
        val c=campaign().copy(primaryListingId="",uploadedOffer=offer)
        PromoteCampaignStore(context).use {assertTrue(it.save(c))}
        PromoteCampaignStore(context).use {store ->
            assertEquals(offer,store.campaign(c.id)!!.uploadedOffer)
            val old=store.readableDatabase.rawQuery("SELECT payload FROM campaigns WHERE id=?",arrayOf(c.id)).use {
                assertTrue(it.moveToFirst());org.json.JSONObject(it.getString(0))
            }
            old.getJSONObject("uploadedOffer").remove("statusDigest")
            val bytes=old.toString()
            store.writableDatabase.execSQL("UPDATE campaigns SET payload=? WHERE id=?",arrayOf(bytes,c.id))
            assertEquals(offer.originalDigest,store.campaign(c.id)!!.uploadedOffer!!.statusDigest)
            store.readableDatabase.rawQuery("SELECT payload FROM campaigns WHERE id=?",arrayOf(c.id)).use {
                assertTrue(it.moveToFirst());assertEquals(bytes,it.getString(0))
            }
        }
    }
    @Test fun activationAnchorsOnceAndPauseResumeRetainsDatesAndReceipts() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();assertTrue(store.save(c));assertTrue(store.setStatus(c.id,PromoteStatus.ACTIVE))
            val active=store.campaign(c.id)!!;assertTrue(active.startsAtMillis>=c.startsAtMillis+9*60_000L)
            assertFalse(store.setStatus(c.id,PromoteStatus.ACTIVE));assertEquals(active,store.campaign(c.id))
            val first=PromoteSchedule.slots(active).first();assertTrue(store.claim(first));assertTrue(store.recordOutcome(c.id,0,SlotOutcome.VERIFIED))
            assertTrue(store.setStatus(c.id,PromoteStatus.PAUSED));assertTrue(store.setStatus(c.id,PromoteStatus.ACTIVE,active.startsAtMillis+86_400_000L))
            assertEquals(active.startsAtMillis,store.campaign(c.id)!!.startsAtMillis);assertEquals(SlotOutcome.VERIFIED,store.slots(c.id).single().outcome)
        }
    }
    @Test fun expiryWithoutAnyWorkStillProducesACurrentTerminalSnapshot() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();store.save(c);store.setStatus(c.id,PromoteStatus.ACTIVE)
            val active=store.campaign(c.id)!!;assertEquals(1,store.settleExpired(active.endsAtMillis+1))
            val observation=store.pendingObservations().single();assertEquals("completed",observation.facts.getString("campaign_status"))
            assertEquals(6,observation.facts.getInt("missed_count"));assertEquals(0,observation.facts.getInt("pending_count"))
            assertEquals(0,store.settleExpired(active.endsAtMillis+2));assertEquals(observation.id,store.pendingObservations().single().id)
        }
    }
    @Test fun lateAckCannotDeleteANewerSnapshotAndLegacyReadsAreNotBackfilled() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();store.save(c.copy(shopScope=""));assertTrue(store.pendingObservations().isEmpty())
            store.campaigns();assertTrue(store.pendingObservations().isEmpty())
            val modern=c.copy(id="modern");store.save(modern);val old=store.pendingObservations().single()
            store.setStatus(modern.id,PromoteStatus.ACTIVE);assertFalse(store.acknowledgeObservation(old.id))
            assertNotEquals(old.id,store.pendingObservations().single().id)
        }
    }
    @Test fun outboxDedupeSurvivesAckAndWrongShopCannotExportProgress() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();store.save(c);val row=store.pendingObservations().single()
            var current=TerminalShopIdentity(8,9,"Other shop",Long.MAX_VALUE,"signed")
            AgentEventOutbox(context) { current }.use { outbox ->
                outbox.bindShop(shop.scope,1);assertFalse(outbox.enqueueCampaignObservation(row));assertTrue(outbox.pending().isEmpty())
                current=shop;assertTrue(outbox.enqueueCampaignObservation(row))
                val event=outbox.pending().single().second;assertEquals("campaign.progress",event.getString("event_type"))
                assertFalse(event.toString().contains("private-"));assertFalse(event.toString().contains("Private item"))
                assertFalse(event.getJSONObject("facts").has("slot_index"))
                assertTrue(outbox.enqueueCampaignObservation(row));assertEquals(1,outbox.pending().size)
                outbox.acknowledge(listOf(row.id));assertTrue(outbox.enqueueCampaignObservation(row));assertTrue(outbox.pending().isEmpty())
            }
        }
    }
    @Test fun provedGroupDeferralKeepsItsOccurrenceAndRetryBudget() {
        WorkQueue(context).use { queue ->
            val item=WorkItem("wa-group-period:example",Domain.WHATSAPP,WorkKind.WA_BROADCAST,
                org.json.JSONObject().put("group_id","group").put("group_target","Example group"),
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1,attempt=2)
            queue.offer(item)
            val result=WorkResult(item,WorkStatus.SKIPPED,noExternalAction=true,deferredForPromote=true,
                failure=FailureInfo(FailureClass.POLICY_BLOCKED,"Owner boost active",true,retryAfterMs=60_000L))
            assertTrue(AmaraWorkLoop.deferPromoteWait(queue,result,1000L))
            queue.readableDatabase.rawQuery("SELECT status,attempt,not_before FROM work_items WHERE dedupe_key=?",arrayOf(item.dedupeKey)).use { row ->
                assertTrue(row.moveToFirst());assertEquals("PENDING",row.getString(0));assertEquals(2,row.getInt(1));assertEquals(61_000L,row.getLong(2))
            }
            assertFalse(AmaraWorkLoop.deferPromoteWait(queue,result.copy(noExternalAction=false),1000L))
        }
    }

    @Test fun originalScopeProofRejectsForeignWorkAndCurrentReportsDoNotRewriteLegacyHistory() {
        val c=campaign().copy(shopScope="");val slot=PromoteSchedule.slots(c).first();val now=System.currentTimeMillis()
        val effect=co.sanaa.agent.core.SideEffectTransaction(PromoteSchedule.workKey(slot),co.sanaa.agent.core.CapabilityIds.POST_TIKTOK,
            "@example_shop","hash",null,co.sanaa.agent.core.SideEffectState.VERIFIED,now,now,"verified")
        val payload=org.json.JSONObject().put("shop_scope",shop.scope).put("listing_id",c.primaryListingId)
            .put("promote_campaign_id",c.id).put("posting_account","@example_shop")
        assertTrue(PromoteScopeProof.matches(c,slot,shop.scope,effect,payload))
        assertFalse(PromoteScopeProof.matches(c,slot,"other",effect,payload))
        assertFalse(PromoteScopeProof.matches(c,slot,shop.scope,effect.copy(idempotencyKey="foreign"),payload))
        assertFalse(PromoteScopeProof.matches(c,slot,shop.scope,effect,payload.put("listing_id","another")))
        PromoteCampaignStore(context).use { store ->
            store.save(c);assertTrue(store.pendingObservations().isEmpty())
            assertTrue(store.queueCurrentProgress(c.id,shop.scope))
            assertEquals("",store.campaign(c.id)!!.shopScope);assertEquals(shop.scope,store.pendingObservations().single().scope)
            assertTrue(store.pendingObservations("other").isEmpty())
        }
    }

    @Test fun pauseStopsNewDispatchButKeepsOriginalReceiptsAndExpiresWithoutAJob() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();store.save(c);store.setStatus(c.id,PromoteStatus.ACTIVE)
            val active=store.campaign(c.id)!!;val slot=PromoteSchedule.slots(active).first()
            assertTrue(PromoteDispatchPolicy.allows(active,PromoteSchedule.workKey(slot)))
            store.claim(slot);store.recordOutcome(c.id,0,SlotOutcome.VERIFIED);store.setStatus(c.id,PromoteStatus.PAUSED)
            assertFalse(PromoteDispatchPolicy.allows(store.campaign(c.id),PromoteSchedule.workKey(slot)))
            assertEquals(1,store.settleExpired(active.endsAtMillis+1));assertEquals(PromoteStatus.COMPLETED,store.campaign(c.id)!!.status)
            assertEquals(1,store.slots(c.id).count { it.outcome==SlotOutcome.VERIFIED });assertEquals(5,store.slots(c.id).count { it.outcome==SlotOutcome.MISSED })
        }
    }
    @Test fun stoppedClaimIsReportedForReviewAndOriginalLateProofUpdatesTheSameSlot() {
        val c = campaign()
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.save(c))
            assertTrue(store.setStatus(c.id, PromoteStatus.ACTIVE))
            val active = store.campaign(c.id)!!
            assertTrue(store.claim(PromoteSchedule.slots(active).first()))
            assertTrue(store.setStatus(c.id, PromoteStatus.CANCELLED))
            val stopped = store.pendingObservations(shop.scope).single().facts
            assertEquals(1, stopped.getInt("uncertain_count"))
            assertEquals(5, stopped.getInt("held_count"))
            assertEquals(0, stopped.getInt("pending_count"))
            assertEquals(SlotOutcome.CLAIMED, store.slots(c.id).first().outcome)
        }
        PromoteCampaignStore(context).use { store ->
            assertTrue(store.recordOutcome(c.id, 0, SlotOutcome.VERIFIED))
            val resolved = store.pendingObservations(shop.scope).single().facts
            assertEquals(1, resolved.getInt("verified_count"))
            assertEquals(0, resolved.getInt("uncertain_count"))
            assertEquals(5, resolved.getInt("held_count"))
            assertFalse(store.setStatus(c.id, PromoteStatus.ACTIVE))
        }
    }

    @Test fun stoppingFillsOnlyUnclaimedSlotsAndPreservesUncertainOriginals() {
        PromoteCampaignStore(context).use { store ->
            val c=campaign();store.save(c);store.setStatus(c.id,PromoteStatus.ACTIVE)
            val active=store.campaign(c.id)!!;val slot=PromoteSchedule.slots(active).first()
            store.claim(slot);store.recordOutcome(c.id,0,SlotOutcome.UNCERTAIN)
            assertTrue(store.setStatus(c.id,PromoteStatus.CANCELLED));assertEquals(1,store.slots(c.id).count { it.outcome==SlotOutcome.UNCERTAIN })
            assertEquals(5,store.slots(c.id).count { it.outcome==SlotOutcome.HELD });assertFalse(store.setStatus(c.id,PromoteStatus.ACTIVE))
        }
    }

    @Test fun unfinishedRecipesSurviveReopenAndCannotCrossShopsOrRetainApproval() {
        val id = java.util.UUID.randomUUID().toString()
        val drafts = PromoteEditorDrafts(context, shop.scope)
        val other = PromoteEditorDrafts(context, "2:4")
        val recipe = org.json.JSONObject().put("scope", shop.scope).put("briefId", id).put("title", "Test offer")
        drafts.save(id, recipe.toString())
        assertEquals(id, PromoteEditorDrafts(context, shop.scope).list().single()["id"])
        assertEquals("Test offer", org.json.JSONObject(drafts.read(id)!!).getString("title"))
        assertTrue(other.list().isEmpty())
        assertNull(other.read(id))
        assertTrue(runCatching { other.save(id, recipe.toString()) }.isFailure)
        assertTrue(runCatching { drafts.save(id, recipe.put("reviewedMovie", "old").toString()) }.isFailure)
        assertTrue(drafts.remove(id))
        assertTrue(drafts.list().isEmpty())
    }
}
