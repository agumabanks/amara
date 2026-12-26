package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.TerminalShopIdentity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AgentEventOutboxTest {
    @Test fun liveReceiptAndOutcomeWaitForTheOriginalShopWhenProofDropsAfterDispatch() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        var available=true
        val key="private-post"
        val item=WorkItem(key,Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
            baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
        val effect=AgentEventOutbox(context) { check(available);shop }.use { store ->
            store.bindShop(shop.scope,1)
            assertTrue(store.enqueueEffect("CLAIMED","post_tiktok",key))
            assertTrue(store.enqueueEffect("VERIFICATION_PENDING","post_tiktok",key))
            val earlier=store.pending()
            store.acknowledge(earlier.map { it.first })
            available=false
            assertTrue(store.enqueueEffect("VERIFIED","post_tiktok",key))
            assertTrue(store.enqueueOutcome(WorkResult(item,WorkStatus.DONE)))
            assertTrue(store.pending().isEmpty())
            assertTrue(store.needsShopObservation(shop.scope))
            assertFalse(store.needsShopObservation("319:37"))
            earlier.last().second.getString("effect_id")
        }
        AgentEventOutbox(context) { shop }.use { store ->
            store.bindShop("319:37",2)
            assertTrue(store.pending().isEmpty())
            store.bindShop(shop.scope,3)
            assertFalse(store.needsShopObservation(shop.scope))
            val events=store.pending().map { it.second }
            assertEquals(listOf("effect.verified","work.outcome"),events.map { it.getString("event_type") })
            assertEquals(effect,events.first().getString("effect_id"))
            assertTrue(events.all { it.getLong("binding_revision")==3L && !it.toString().contains(key) })
            assertEquals(1,events.map { it.getString("attempt_id") }.distinct().size)
            store.bindShop(shop.scope,4)
            assertEquals(2,store.pendingCount())
        }
    }

    @Test fun noNewClaimOrDifferentAttemptCanUseTheLiveReportingScope() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        var available=true
        AgentEventOutbox(context) { check(available);shop }.use { store ->
            store.bindShop(shop.scope,1)
            val cap="post_whatsapp_group_status"
            assertTrue(store.enqueueEffect("CLAIMED",cap,"external",1,"work"))
            available=false
            assertFalse(store.enqueueEffect("CLAIMED",cap,"external",1,"work"))
            assertFalse(store.enqueueEffect("UNCERTAIN",cap,"external",2,"work"))
            assertFalse(store.enqueueEffect("UNCERTAIN",cap,"external",1,"unrelated"))
            assertFalse(store.enqueueEffect("UNCERTAIN","post_tiktok","external",1,"work"))
            assertFalse(store.enqueueEffect("UNCERTAIN",cap,"another",1,"work"))
            assertFalse(store.needsShopObservation(shop.scope))
            assertTrue(store.enqueueEffect("UNCERTAIN",cap,"external",1,"work"))
            assertTrue(store.needsShopObservation(shop.scope))
            assertEquals(1,store.pendingCount())
            store.bindShop(shop.scope,2)
            assertEquals("effect.uncertain",store.pending().last().second.getString("event_type"))
        }
    }

    @Test fun liveReceiptCannotFollowADeviceToAnotherShop() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val original=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        var shop=original
        AgentEventOutbox(context) { shop }.use { store ->
            store.bindShop(shop.scope,1)
            assertTrue(store.enqueueEffect("CLAIMED","post_tiktok","entry"))
            store.acknowledge(store.pending().map { it.first })
            shop=TerminalShopIdentity(319,37,"B",Long.MAX_VALUE,"signed")
            store.bindShop(shop.scope,2)
            assertTrue(store.enqueueEffect("VERIFIED","post_tiktok","entry"))
            assertTrue(store.pending().isEmpty())
            assertFalse(store.needsShopObservation(shop.scope))
            assertTrue(store.needsShopObservation(original.scope))
            shop=original
            store.bindShop(shop.scope,3)
            assertEquals(3L,store.pending().single().second.getLong("binding_revision"))
        }
    }

    @Test fun conversationSignalsRemainDeduplicatedAfterAcknowledgementAndRestart() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        AgentEventOutbox(context) {shop}.use {store ->
            store.bindShop(shop.scope,1)
            assertFalse(store.enqueueConversationSignal("319:37","private-key","identity_question"))
            assertFalse(store.enqueueConversationSignal(shop.scope,"private-key","private text"))
            assertTrue(store.enqueueConversationSignal(shop.scope,"private-key","identity_question"))
            val pending=store.pending().single()
            assertFalse(pending.second.toString().contains("private-key"))
            store.acknowledge(listOf(pending.first))
        }
        AgentEventOutbox(context) {shop}.use {store ->
            assertFalse(store.enqueueConversationSignal(shop.scope,"private-key","identity_question"))
            assertTrue(store.pending().isEmpty())
        }
    }
    @Test fun previousDayReceiptReviewUploadsOnlyPrivacyFilteredLearningFactsOncePerDay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val shop = TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed")
        AgentEventOutbox(context) { shop }.use { store ->
            store.bindShop(shop.scope, 1)
            val digest = "a".repeat(64)
            assertTrue(store.enqueueWhatsAppReceiptReview("2026-12-03", 12, 3, digest))
            assertFalse(store.enqueueWhatsAppReceiptReview("2026-12-03", 12, 3, digest))
            val event = store.pending().single().second
            assertEquals("learning.candidate", event.getString("event_type"))
            assertEquals("previous_day_group_receipts", event.getString("reason_code"))
            assertEquals("whatsapp", event.getString("platform"))
            assertEquals("unknown_receipt_review", event.getJSONObject("facts").getString("trace_kind"))
            assertFalse(event.toString().contains("Naalya"))
            assertFalse(event.toString().contains("caption"))
            assertFalse(store.enqueueWhatsAppReceiptReview("2026-12-03", 12, 3, "not-a-digest"))
        }
    }
    @Test fun unboundEffectsSurviveRestartUntilTheirOriginalShopIsConfirmed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val shop = TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed")
        AgentEventOutbox(context) { shop }.use { store ->
            assertTrue(store.enqueueEffect("VERIFIED", "reply_whatsapp", "private-effect"))
            assertTrue(store.pending().isEmpty())
        }
        AgentEventOutbox(context) { shop }.use { store ->
            store.bindShop("319:37", 2)
            assertTrue(store.pending().isEmpty())
            store.bindShop(shop.scope, 3)
            val event = store.pending().single().second
            assertEquals(3L, event.getLong("binding_revision"))
            assertEquals("effect.verified", event.getString("event_type"))
            assertFalse(event.has("local_scope"))
            store.waitForBinding(store.pending().single().first)
            assertTrue(store.pending().isEmpty())
            store.bindShop("319:37", 4)
            assertTrue(store.pending().isEmpty())
            store.bindShop(shop.scope, 5)
            assertEquals(5L, store.pending().single().second.getLong("binding_revision"))
        }
    }

    @Test fun skippedPartialAndEscalatedRemainDistinctWithoutPrivateReasons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val outbox = AgentEventOutbox(context) { TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed") }
        outbox.bindShop("254:24", 1)
        val item = WorkItem("private-contact:private-body", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)
        listOf(WorkStatus.SKIPPED, WorkStatus.PARTIAL, WorkStatus.ESCALATED).forEachIndexed { index, status ->
            assertTrue(outbox.enqueueOutcome(WorkResult(item.copy(attempt = index), status,
                outcomeFacts = listOf("private-body"))))
        }
        val events = outbox.pending().map { it.second }
        assertEquals(listOf("skipped", "partial", "escalated"), events.map { it.getString("status") })
        assertFalse(events.joinToString().contains("private-body"))
        outbox.close()
    }

    @Test fun groupReferenceMatchesTheEffectButDoesNotPostOrClaimVerification() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        val key="wa-group-status:v3:180:1234:abc123:gallery:1"
        AgentEventOutbox(context) {shop}.use { store ->
            store.bindShop(shop.scope,1)
            assertEquals("",store.groupStatusReference(shop.scope,key))
            assertTrue(store.enqueueEffect("UNCERTAIN",co.sanaa.agent.core.CapabilityIds.POST_WHATSAPP_GROUP_STATUS,key))
            val effect=store.pending().single().second.getString("effect_id")
            assertEquals(effect.take(13),store.groupStatusReference(shop.scope,key))
            assertEquals("",store.groupStatusReference("319:37",key))
            assertEquals("",store.groupStatusReference(shop.scope,"another-operation"))
            assertEquals("effect.uncertain",store.pending().single().second.getString("event_type"))
        }
    }

    @Test fun effectTransitionsLinkToWorkWithoutExportingTarget() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val outbox = AgentEventOutbox(context) { TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed") }
        outbox.bindShop("254:24", 1)
        val privateKey = "customer:+256700000001:private-body"
        assertTrue(outbox.enqueueEffect("CLAIMED", "post_tiktok", privateKey))
        assertTrue(outbox.enqueueEffect("VERIFICATION_PENDING", "post_tiktok", privateKey))
        assertTrue(outbox.enqueueEffect("VERIFIED", "post_tiktok", privateKey))
        val events = outbox.pending().map { it.second }
        assertEquals(listOf("effect.claimed", "effect.dispatched", "effect.verified"), events.map { it.getString("event_type") })
        assertEquals(1, events.map { it.getString("effect_id") }.distinct().size)
        assertEquals(1, events.map { it.getString("job_id") }.distinct().size)
        assertEquals("device_verifier", events.last().getJSONObject("facts").getString("verification_method"))
        assertFalse(events.joinToString().contains("+256700000001"))
        val work = WorkResult(WorkItem(privateKey, Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1), WorkStatus.DONE)
        assertTrue(outbox.enqueueOutcome(work))
        assertEquals(events[0].getString("job_id"), outbox.pending().last().second.getString("job_id"))
        assertEquals(events[0].getString("attempt_id"), outbox.pending().last().second.getString("attempt_id"))
        outbox.close()
    }

    @Test fun replyEffectUsesInboundJobAndItsOwnStableEffectIdentity() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        val outbox = AgentEventOutbox(context) { TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed") }
        outbox.bindShop("254:24", 1)
        val workKey = "inbound:private-contact:private-message"
        val effectKey = "human-reply:private-contact:private-message:hash"
        assertTrue(outbox.enqueueEffect("CLAIMED", "reply_whatsapp", effectKey, 2, workKey))
        assertTrue(outbox.enqueueEffect("VERIFIED", "reply_whatsapp", effectKey, 2, workKey))
        val item = WorkItem(workKey, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1, attempt = 2)
        assertTrue(outbox.enqueueOutcome(WorkResult(item, WorkStatus.DONE)))
        val events = outbox.pending().map { it.second }
        assertEquals(1, events.map { it.getString("job_id") }.distinct().size)
        assertEquals(1, events.map { it.getString("attempt_id") }.distinct().size)
        assertEquals(events[0].getString("effect_id"), events[1].getString("effect_id"))
        assertFalse(events.joinToString().contains("private-contact"))
        assertFalse(events.joinToString().contains("private-message"))
        outbox.close()
    }

    @Test fun signedBindingAndRestartKeepPrivateWorkOutcomesScoped() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding", 0).edit().clear().commit()
        var shop = TerminalShopIdentity(254, 24, "A", Long.MAX_VALUE, "signed")
        val outbox = AgentEventOutbox(context) { shop }
        val item = WorkItem("customer:+256700000001:private-body", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)
        val outcome = WorkResult(item, WorkStatus.DONE, outcomeFacts = listOf("private customer message"))
        assertTrue(outbox.enqueueOutcome(outcome))
        assertTrue(outbox.pending().isEmpty())
        outbox.bindShop("other:shop", 9)
        assertTrue(outbox.pending().isEmpty())
        outbox.bindShop("254:24", 1)
        val first = outbox.pending().single().second
        assertEquals(1, first.getLong("binding_revision"))
        assertEquals("completed", first.getString("status"))
        assertFalse(first.toString().contains("+256700000001"))
        assertFalse(first.toString().contains("private customer message"))

        shop = TerminalShopIdentity(319, 37, "B", Long.MAX_VALUE, "signed")
        assertTrue(outbox.enqueueOutcome(outcome.copy(item = item.copy(attempt = 1))))
        assertEquals(1, outbox.pending().size)
        outbox.bindShop("319:37", 2)
        val restarted = AgentEventOutbox(context) { shop }
        val pending = restarted.pending()
        assertEquals(2, pending.size)
        assertEquals(2, pending[1].second.getLong("binding_revision"))
        assertEquals(first.getString("job_id"), pending[1].second.getString("job_id"))
        assertNotEquals(first.getString("attempt_id"), pending[1].second.getString("attempt_id"))
        restarted.acknowledge(listOf(pending[0].first))
        assertEquals(1, restarted.pendingCount())
        assertTrue(restarted.enqueueOutcome(outcome.copy(item = item.copy(attempt = 2))))
        assertTrue(restarted.pending().last().second.getLong("sequence") > pending[1].second.getLong("sequence"))
        assertEquals("media_dimensions_invalid", restarted.safeReasonCode("Invalid or oversized TikTok image dimensions for private customer data"))
        assertEquals("draft_needs_owner", restarted.safeReasonCode(co.sanaa.agent.actions.TikTokDraftResume.OWNER_MESSAGE))
        assertEquals("search_navigation_unavailable", restarted.safeReasonCode(
            "Exact group conversation could not be verified: search_surface: search control unavailable after bounded recovery"))
        assertEquals("origin_thread_empty", restarted.safeReasonCode("Could not open and verify the exact WhatsApp chat: origin_thread_empty"))
        assertEquals("origin_chat_unverified", restarted.safeReasonCode("Could not open and verify the exact WhatsApp chat: private customer data"))
        assertNull(restarted.safeReasonCode("private customer data"))
        restarted.close()
        outbox.close()
    }

    @Test fun additionalAudienceIsDistinctFromDeliveryUncertainty() {
        AgentEventOutbox(ApplicationProvider.getApplicationContext<Context>()).use { store ->
            assertEquals("status_extra_audience",store.safeReasonCode(
                "WhatsApp My Status shows additional sharing destinations. No send attempted."))
            assertNull(store.safeReasonCode("Status may have published"))
        }
    }

    @Test fun socialEffectsAndJobsKeepTheOriginalShopAndChannelEvenWhenTheLeaseDrops() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        var valid=true
        AgentEventOutbox(context) { check(valid);shop }.use { store ->
            store.bindShop(shop.scope,1)
            for((channel,capability,kind) in listOf(Triple("instagram","post_instagram",WorkKind.INSTAGRAM_PUBLISH),
                Triple("youtube","post_youtube_short",WorkKind.YOUTUBE_SHORT_PUBLISH))) {
                val job=WorkItem("private-job",if(channel=="instagram")Domain.INSTAGRAM else Domain.YOUTUBE,
                    kind,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
                assertTrue(store.enqueueEffect("CLAIMED",capability,"private-effect",workKey=job.dedupeKey))
                valid=false
                assertTrue(store.enqueueEffect("VERIFICATION_PENDING",capability,"private-effect",workKey=job.dedupeKey))
                assertTrue(store.enqueueEffect("UNCERTAIN",capability,"private-effect",workKey=job.dedupeKey))
                assertTrue(store.enqueueOutcome(WorkResult(job,WorkStatus.ESCALATED)))
                assertEquals(1,store.pending().size)
                valid=true
                store.bindShop(shop.scope,2)
                val events=store.pending()
                assertEquals(4,events.size)
                assertTrue(events.all { it.second.getString("platform")==channel && "private-" !in it.second.toString() })
                store.acknowledge(events.map { it.first })
            }
        }
    }

    @Test fun setupHoldsAreDeduplicatedSeparateFromClaimsAndExcludeFreeText() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(AgentEventOutbox.DATABASE_NAME)
        context.getSharedPreferences("amara_event_binding",0).edit().clear().commit()
        val shop=TerminalShopIdentity(254,24,"A",Long.MAX_VALUE,"signed")
        AgentEventOutbox(context) { shop }.use { store ->
            store.bindShop(shop.scope,1)
            assertFalse(store.enqueueSetup("wrong","instagram","disabled"))
            assertFalse(store.enqueueSetup(shop.scope,"youtube","private account"))
            assertFalse(store.enqueueSetup(shop.scope,"instagram","channel_missing"))
            assertTrue(store.enqueueSetup(shop.scope,"youtube","review_required"))
            assertFalse(store.enqueueSetup(shop.scope,"youtube","review_required"))
            assertTrue(store.enqueueSetup(shop.scope,"youtube","configured"))
            assertTrue(store.enqueueSetup(shop.scope,"instagram","disabled"))
            assertTrue(store.enqueueSetup(shop.scope,"whatsapp","group_assignment_missing"))
            assertTrue(store.enqueueSetup(shop.scope,"tiktok","community_disabled"))
            val rows=store.pending().map { it.second }
            assertEquals(5,rows.size)
            assertFalse(store.enqueueShortsReadLimit("wrong"))
            assertTrue(store.enqueueShortsReadLimit(shop.scope))
            val exhausted=store.pending().last().second
            assertEquals("shorts_proof_reads",exhausted.getString("operation"))
            assertEquals(4,exhausted.getJSONObject("facts").getInt("retry_count"))
            assertFalse(exhausted.has("effect_id"))
            assertTrue(rows.all { it.getString("event_type")=="brain.trace" && !it.has("effect_id") && !it.has("job_id") })
        }
    }
}
