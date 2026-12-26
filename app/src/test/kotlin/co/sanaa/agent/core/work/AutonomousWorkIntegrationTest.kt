package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.WhatsAppScreenSnapshot
import co.sanaa.agent.actions.SokoAlert
import co.sanaa.agent.core.ChatStore
import co.sanaa.agent.core.AutonomyController
import co.sanaa.agent.core.market.JijiScraper
import co.sanaa.agent.core.market.MarketDatabase
import co.sanaa.agent.core.knowledge.LearningDatabase
import co.sanaa.agent.core.knowledge.LearningLoop
import co.sanaa.agent.modules.HumanConversationEngine
import co.sanaa.agent.core.work.sources.InternalSource
import co.sanaa.agent.core.work.sources.TikTokWorkSource
import co.sanaa.agent.core.work.sources.WhatsAppFollowUpSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AutonomousWorkIntegrationTest {
    private lateinit var context: Context

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("amara_work_queue.db")
        context.deleteDatabase("amara_chats.db")
        context.deleteDatabase("amara_market.db")
        context.deleteDatabase("amara_learning.db")
        context.getSharedPreferences("battery_work_hold", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun currentChannelHoursUpdatePendingWorkWithoutReleasingHoldsOrCampaigns() {
        WorkQueue(context).use { queue ->
            val report = ManagerReportWork.from("+256700000001", "hours", "Report")!!
            val held = report.copy(dedupeKey = "held-hours")
            val broadcast = report.copy(dedupeKey = "campaign-hours", kind = WorkKind.WA_BROADCAST)
            val story = report.copy(dedupeKey = "story-hours", domain = Domain.TIKTOK, kind = WorkKind.TIKTOK_STORY_PUBLISH)
            listOf(report, held, broadcast, story).forEach(queue::offer)
            queue.requireReview(held, "Uncertain")
            val later = System.currentTimeMillis() + 120000
            queue.deferPending(report.dedupeKey, later)
            assertEquals(2, queue.refreshPendingChannelHours(true, true))
            assertTrue(queue.allPending().first { it.dedupeKey == report.dedupeKey }.payload.optBoolean("owner_always_on"))
            assertFalse(queue.allPending().first { it.kind == WorkKind.WA_BROADCAST }.payload.optBoolean("owner_always_on"))
            val exported = queue.evaluationSnapshot()
            assertTrue((0 until exported.length()).any { exported.getJSONObject(it).optLong("not_before") == later })
            assertEquals(1, (queue.dashboard()["needsReview"] as List<*>).size)
            assertEquals(2, queue.refreshPendingChannelHours(false, false))
            assertTrue(queue.allPending().none { it.payload.optBoolean("owner_always_on") })
            val command = report.copy(dedupeKey = "explicit-owner-hours", payload = org.json.JSONObject()
                .put("owner_command", true).put("owner_always_on", true))
            queue.offer(command)
            assertEquals(0, queue.refreshPendingChannelHours(false, false))
            assertTrue(queue.allPending().first { it.dedupeKey == command.dedupeKey }.payload.optBoolean("owner_always_on"))
        }
    }

    @Test fun repairedTikTokBreakersReleaseOnlyPreUpdateOwnerCommands() {
        val now = System.currentTimeMillis()
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context).use { governor ->
            for (kind in listOf(WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_COMMENT_REPLY)) {
                governor.writableDatabase.execSQL(
                    "INSERT INTO kind_breakers(kind,last_trip_at,cooldown_until,consecutive_failures,attempts_total,failures_total) VALUES (?,?,?,?,?,?)",
                    arrayOf<Any>(kind.name, now - 1_000, now + 60_000, 3, 9, 6),
                )
            }
            governor.writableDatabase.execSQL(
                "INSERT INTO kind_breakers(kind,last_trip_at,cooldown_until) VALUES (?,?,?)",
                arrayOf<Any>(WorkKind.WA_REPLY_INBOUND.name, now - 1_000, now + 60_000),
            )
            assertEquals(2, governor.clearCooldownsTrippedBefore(
                setOf(WorkKind.TIKTOK_POST_PUBLISH, WorkKind.TIKTOK_COMMENT_REPLY), now,
            ))
            assertFalse(governor.isKindBreakerOpen(WorkKind.TIKTOK_POST_PUBLISH))
            assertFalse(governor.isKindBreakerOpen(WorkKind.TIKTOK_COMMENT_REPLY))
            assertTrue(governor.isKindBreakerOpen(WorkKind.WA_REPLY_INBOUND))
            governor.readableDatabase.rawQuery(
                "SELECT consecutive_failures,attempts_total,failures_total FROM kind_breakers WHERE kind=?",
                arrayOf(WorkKind.TIKTOK_POST_PUBLISH.name),
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals(0, it.getInt(0))
                assertEquals(9, it.getInt(1))
                assertEquals(6, it.getInt(2))
            }
        }
        WorkQueue(context).use { queue ->
            fun item(key: String, owner: Boolean, kind: WorkKind) = WorkItem(
                key, Domain.TIKTOK, kind,
                payload = org.json.JSONObject().put("owner_command", owner),
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
            )
            val ownerPost = item("owner-post", true, WorkKind.TIKTOK_POST_PUBLISH)
            val ownerComment = item("owner-comment", true, WorkKind.TIKTOK_COMMENT_REPLY)
            val scheduled = item("scheduled-story", false, WorkKind.TIKTOK_STORY_PUBLISH)
            listOf(ownerPost, ownerComment, scheduled).forEach(queue::offer)
            listOf(ownerPost, ownerComment, scheduled).forEach { queue.deferPending(it.dedupeKey, now + 60_000) }
            assertEquals(setOf(ownerPost.dedupeKey, ownerComment.dedupeKey),
                queue.releaseOwnerTikTokDeferrals(now).toSet())
            assertEquals(setOf(ownerPost.dedupeKey, ownerComment.dedupeKey),
                queue.allPending().filter { it.payload.optBoolean("owner_command") }.map { it.dedupeKey }.toSet())
            val snapshot = queue.evaluationSnapshot()
            assertTrue((0 until snapshot.length()).any {
                val row = snapshot.getJSONObject(it)
                row.optString("key") == co.sanaa.agent.core.ContentHashing.hash(scheduled.dedupeKey) &&
                    row.optLong("not_before") == now + 60_000
            })
        }
    }

    @Test fun ownerReviewClosurePreservesHistoryAndCannotReplayWork() {
        WorkQueue(context).use { queue ->
            val item = ManagerReportWork.from("+256700000001", "review-close", "Payment question")!!
            queue.offer(item)
            assertFalse(queue.closeReview(item.dedupeKey, "handled_elsewhere"))
            queue.requireReview(item, "Delivery uncertain")
            assertFalse(queue.closeReview(item.dedupeKey, "retry"))
            assertTrue(queue.closeReview(item.dedupeKey, "handled_elsewhere"))
            assertFalse(queue.closeReview(item.dedupeKey, "handled_elsewhere"))
            assertTrue((queue.dashboard()["needsReview"] as List<*>).isEmpty())
            queue.expireStale(System.currentTimeMillis() + 7 * 86_400_000L)
            assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(item))
            assertTrue(queue.allPending().isEmpty())
            queue.readableDatabase.rawQuery("SELECT status,payload FROM work_items WHERE dedupe_key=?", arrayOf(item.dedupeKey)).use {
                assertTrue(it.moveToFirst())
                assertEquals("OWNER_CLOSED", it.getString(0))
                val payload = org.json.JSONObject(it.getString(1))
                assertEquals("Delivery uncertain", payload.getString("review_reason"))
                assertEquals("handled_elsewhere", payload.getString("owner_disposition"))
            }
        }
    }

    @Test fun outOfOrderDistinctQuestionsSurviveAndExactReplaysStayDeduplicated() {
        WorkQueue(context).use { queue ->
            fun inbound(key: String, at: Long, identity: String = "origin-a") = WorkItem(
                dedupeKey = key, domain = Domain.WHATSAPP, kind = WorkKind.WA_REPLY_INBOUND,
                payload = org.json.JSONObject().put("inbound",true).put("conversation_identity", identity)
                    .put("conversation","Customer").put("message","Question $at").put("inbound_message_at",at),
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
            )
            val latest = inbound("new-question",200)
            assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(latest))
            assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(inbound("late-old-question",100)))
            assertEquals(setOf(latest.dedupeKey, "late-old-question"),queue.allPending().map { it.dedupeKey }.toSet())
            queue.complete(latest.dedupeKey)
            assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(inbound("late-old-question",100)))
            assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(inbound("other-customer",100,"origin-b")))
            assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(inbound("newer-question",300)))
            val missed = inbound("missed-call",400).copy(payload = org.json.JSONObject(latest.payload.toString()).put("is_missed_call",true))
            queue.offer(missed)
            queue.compactPendingBacklog()
            assertEquals(4,queue.allPending().size)
        }
    }

    @Test fun managerReportsSurviveStartupCompaction() {
        WorkQueue(context).use { queue ->
            val report = ManagerReportWork.from("+256700000001", "health", "Some work is waiting")!!
            queue.offer(report)
            queue.compactPendingBacklog()
            assertEquals(report.dedupeKey, queue.allPending().single().dedupeKey)
        }
    }

    @Test fun dashboardSeparatesDueScheduledAndReviewWithExactWakeTime() {
        WorkQueue(context).use { queue ->
            val now = System.currentTimeMillis()
            val report = ManagerReportWork.from("+256700000001", "due", "Due")!!
            val later = ManagerReportWork.from("+256700000001", "later", "Later")!!
            val review = ManagerReportWork.from("+256700000001", "review", "Uncertain")!!
            listOf(report, later, review).forEach(queue::offer)
            queue.deferPending(later.dedupeKey, now + 120000)
            queue.requireReview(review, "Delivery uncertain")
            val dashboard = queue.dashboard(now + 1)
            assertEquals(1, dashboard["dueCount"])
            assertEquals(1, dashboard["scheduledCount"])
            assertEquals(now + 120000, dashboard["nextDueAt"])
            assertEquals(1, (dashboard["needsReview"] as List<*>).size)
            assertEquals(30000L, queue.nextWakeDelayMillis(now))
            assertEquals(10L, queue.nextWakeDelayMillis(now + 119990))
            val exported = queue.evaluationSnapshot()
            assertTrue((0 until exported.length()).any { exported.getJSONObject(it).optLong("not_before") == now + 120000 })
        }
    }

    @Test fun ownerWarningIsBoundedAndDoesNotClaimDelivery() {
        val message = ManagerReportWork.blockerMessage(List(8) { "Blocker $it " + "x".repeat(300) })
        assertTrue(message.length < 1600)
        assertTrue(message.contains("Plus 4 other issues"))
        assertTrue(message.contains("doesn’t confirm customer replies or deliveries"))
        assertEquals(1, Regex("• Battery").findAll(ManagerReportWork.blockerMessage(listOf("Battery", "Battery"))).count())
    }

    private fun snapshot(
        ownerActive: Boolean = false,
        network: Boolean = true,
        hour: Int = 12,
        quiet: Boolean = false,
    ) = WorldSnapshot(ownerActive, false, 80, ThermalState.NORMAL, network, hour, quiet, 0, 0, 0)

    @Test fun disconnectedControlDefersOnlyScreenWorkWithoutAttemptOrBreakerChanges() {
        WorkQueue(context).use { queue ->
            var bound=false
            val budgeter=PhoneTimeBudgeter(context,screenControlAvailable={bound})
            val screen=WorkItem("unbound-reply",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                baseValueKes=200.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=45,requires=setOf(Capability.SCREEN))
            val internal=screen.copy(dedupeKey="read-only-health",domain=Domain.INTERNAL,
                kind=WorkKind.INTERNAL_HEALTH_CHECK,requires=emptySet())
            queue.offer(screen);queue.offer(internal)
            val world=snapshot();val reasons=mutableListOf<String>()
            assertNotNull(budgeter.selectEligible(queue,world) { _,reason -> reasons.add(reason) })
            assertEquals(1,reasons.size);assertTrue(reasons.single().contains("disconnected"))
            assertEquals(internal.dedupeKey,queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertEquals(0,queue.allPending().single { it.dedupeKey==screen.dedupeKey }.attempt)
            assertNull(budgeter.requestSession(world,screen))
            bound=true
            assertNotNull(budgeter.requestSession(world,screen))
        }
    }
    @Test fun blockedScreenHeadDoesNotStarveBackgroundWorkOrConsumeAnAttempt() {
        WorkQueue(context).use { queue ->
            val screen = WorkItem("blocked-publish", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes = 200.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
                requires = setOf(Capability.SCREEN))
            val background = screen.copy(dedupeKey = "background-health", domain = Domain.INTERNAL,
                kind = WorkKind.INTERNAL_HEALTH_CHECK, requires = emptySet())
            queue.offer(screen)
            queue.offer(background)
            val world = snapshot(quiet = true).copy(screenMinutesUsedToday = 90)
            val deferred = mutableListOf<String>()
            val grant = PhoneTimeBudgeter(context).selectEligible(queue, world) { item, _ -> deferred.add(item.dedupeKey) }
            assertNotNull(grant)
            assertEquals(listOf(screen.dedupeKey), deferred)
            assertEquals(background.dedupeKey, queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertEquals(0, queue.allPending().single { it.dedupeKey == screen.dedupeKey }.attempt)
            assertNull(PhoneTimeBudgeter(context).requestSession(world, screen))
            assertNotNull(PhoneTimeBudgeter(context).requestSession(world, background))
        }
    }

    @Test fun expiredLeaseDeniedAdmissionCannotBlockBackgroundOrBeRearmed() {
        WorkQueue(context).use { queue ->
            val screen = WorkItem("expired-lease", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
                requires = setOf(Capability.SCREEN))
            queue.offer(screen)
            assertTrue(queue.markInFlight(screen.dedupeKey, -1_000))
            queue.offer(screen.copy(dedupeKey = "health-after-lease", domain = Domain.INTERNAL,
                kind = WorkKind.INTERNAL_HEALTH_CHECK, requires = emptySet()))
            assertNotNull(PhoneTimeBudgeter(context).selectEligible(queue, snapshot(quiet = true)))
            assertEquals(listOf("health-after-lease"), queue.allPending().map { it.dedupeKey })
        }
    }

    @Test fun admissionScanIsBoundedAndBlockedWorkRemainsPending() {
        WorkQueue(context).use { queue ->
            repeat(60) { index ->
                queue.offer(WorkItem("blocked-$index", Domain.entries[index % Domain.entries.size], WorkKind.WA_BROADCAST,
                    baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
                    requires = setOf(Capability.SCREEN)))
            }
            var deferred = 0
            assertNull(PhoneTimeBudgeter(context).selectEligible(queue, snapshot(quiet = true)) { _, _ -> deferred++ })
            assertEquals(50, deferred)
            assertEquals(60, queue.allPending().size)
            assertTrue(queue.allPending().all { it.attempt == 0 })
        }
    }

    @Test fun pendingCooldownDoesNotRearmCompletedWorkOrCountAttempt() {
        WorkQueue(context).use { queue ->
            val item = WorkItem("cooldown", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=100.0, urgencyHalfLifeHours=1.0, estimatedScreenSeconds=60)
            queue.offer(item)
            assertTrue(queue.deferPending(item.dedupeKey, System.currentTimeMillis()+60_000))
            assertNull(queue.peekBest(System.currentTimeMillis()))
            assertEquals(0, queue.allPending().single().attempt)
            queue.complete(item.dedupeKey)
            assertFalse(queue.deferPending(item.dedupeKey, 0))
            assertTrue(queue.allPending().isEmpty())
        }
    }

    @Test fun replayOfCompletedNotificationCannotDeleteNewerCustomerWork() {
        WorkQueue(context).use { queue ->
            val old = WorkItem("old-notification", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                payload = org.json.JSONObject().put("conversation_identity", "same-customer"),
                baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30)
            queue.offer(old)
            queue.complete(old.dedupeKey)
            queue.offer(old.copy(dedupeKey = "new-question"))
            assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(old))
            assertEquals("new-question", queue.allPending().single().dedupeKey)
        }
    }

    @Test fun sameNameDistinctOriginsNeverSupersedeEachOther() {
        WorkQueue(context).use { queue ->
            fun item(key:String,id:String)=WorkItem(key,Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                payload=org.json.JSONObject().put("conversation","Sam").put("conversation_identity",id).put("message","hello"),
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=20)
            queue.offer(item("sam1","origin1"));queue.offer(item("sam2","origin2"));queue.offer(item("sam1-new","origin1"))
            queue.compactPendingBacklog()
            assertEquals(setOf("sam1","sam2","sam1-new"),queue.allPending().map { it.dedupeKey }.toSet())
        }
    }

    @Test fun unresolvedReplySurvivesExpiryWithoutBlockingOtherWork() {
        WorkQueue(context).use { queue ->
            val item=WorkItem("unresolved",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30)
            queue.offer(item);queue.requireReview(item,"Delivery unproven")
            queue.expireStale(System.currentTimeMillis()+72*3_600_000L)
            assertEquals(1,(queue.dashboard()["needsReview"] as List<*>).size)
            assertNull(queue.peekBest(System.currentTimeMillis()))
            queue.offer(item.copy(dedupeKey="next-customer"))
            assertEquals("next-customer",queue.peekBest(System.currentTimeMillis())!!.dedupeKey)
        }
    }

    @Test fun duePublishingPrecedesBrowsingButCustomerReplyWins() {
        WorkQueue(context).use { queue ->
            val base=WorkItem("social",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,
                baseValueKes=99999.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30)
            queue.offer(base)
            queue.offer(base.copy(dedupeKey="due",kind=WorkKind.TIKTOK_POST_PUBLISH,baseValueKes=1.0))
            assertEquals("due",queue.peekBest(System.currentTimeMillis())!!.dedupeKey)
            queue.offer(base.copy(dedupeKey="inbound",domain=Domain.WHATSAPP,kind=WorkKind.WA_REPLY_INBOUND,baseValueKes=0.1))
            assertEquals("inbound",queue.peekBest(System.currentTimeMillis())!!.dedupeKey)
        }
    }

    @Test fun dueShortsCannotBeCrowdedOutAndChannelsTakeTheirOldestTurn() {
        WorkQueue(context).use { queue ->
            val now=System.currentTimeMillis()
            val base=WorkItem("research",Domain.INTERNAL,WorkKind.SOKO_AUDIT,
                baseValueKes=99999.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30,createdAt=now-1000)
            repeat(60) { queue.offer(base.copy(dedupeKey="research-$it")) }
            queue.offer(base.copy(dedupeKey="short",domain=Domain.YOUTUBE,kind=WorkKind.YOUTUBE_SHORT_PUBLISH,
                baseValueKes=0.1,createdAt=now-500))
            queue.offer(base.copy(dedupeKey="tiktok",domain=Domain.TIKTOK,kind=WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=1000.0,createdAt=now))
            assertEquals("short",queue.peekBest(now)!!.dedupeKey)
            queue.deferPending("short",now+30*60_000L)
            assertEquals("tiktok",queue.peekBest(now)!!.dedupeKey)
            queue.offer(base.copy(dedupeKey="customer",domain=Domain.WHATSAPP,kind=WorkKind.WA_REPLY_INBOUND,
                baseValueKes=0.01,createdAt=now+1))
            assertEquals("customer",queue.peekBest(now+1)!!.dedupeKey)
            queue.deferPending("customer",now+30*60_000L)
            queue.deferPending("tiktok",now+30*60_000L)
            assertTrue(queue.peekBest(now+1)!!.dedupeKey.startsWith("research-"))
        }
    }

    @Test fun brokenOutcomeReporterDoesNotPreventNextReporter(): Unit = runBlocking {
        var failures=0;var nextRan=false
        AmaraWorkLoop.isolateReporting({ throw IllegalStateException("analytics unavailable") }, { failures++ })
        AmaraWorkLoop.isolateReporting({ nextRan=true }, { failures++ })
        assertEquals(1,failures);assertTrue(nextRan)
        try {
            AmaraWorkLoop.isolateReporting({ throw kotlinx.coroutines.CancellationException("stop") }, { failures++ })
            throw AssertionError("Cancellation must propagate")
        } catch (_: kotlinx.coroutines.CancellationException) { assertEquals(1,failures) }
    }

    @Test fun taskDeadlinesBoundQueueOccupancy() {
        assertEquals(180_000L, AmaraWorkLoop.itemTimeoutMs(WorkKind.WA_REPLY_INBOUND))
        assertEquals(240_000L, AmaraWorkLoop.itemTimeoutMs(WorkKind.WA_BROADCAST))
        assertEquals(120_000L, AmaraWorkLoop.itemTimeoutMs(WorkKind.JUMIA_CAPTURE))
        assertEquals(480_000L, AmaraWorkLoop.itemTimeoutMs(WorkKind.TIKTOK_POST_PUBLISH))
        assertEquals(600_000L, AmaraWorkLoop.itemTimeoutMs(WorkKind.YOUTUBE_SHORT_PUBLISH))
        assertTrue(WorkKind.entries.all { AmaraWorkLoop.itemTimeoutMs(it) in 1..600_000L })
    }

    @Test fun groupWorkCatchesUpDuringDayAndUsesOnlyAllowedTargets() = runBlocking {
        var enabled = true
        var targets = listOf(co.sanaa.agent.core.work.sources.GroupDestination("wa-origin:group-1", "Naalya E-Trade"))
        val source = co.sanaa.agent.core.work.sources.WhatsAppGroupSource({ enabled }, { targets }, { "2026-09-05" })
        val first = source.propose(snapshot(hour = 15)).single()
        assertEquals("Naalya E-Trade", first.payload.getString("group_target"))
        assertEquals("wa-origin:group-1", first.payload.getString("group_id"))
        assertEquals(first.dedupeKey, source.propose(snapshot(hour = 19)).single().dedupeKey)
        assertEquals(first.dedupeKey, source.propose(snapshot(hour = 21, quiet = false)).single().dedupeKey)
        targets = listOf(co.sanaa.agent.core.work.sources.GroupDestination("wa-origin:group-1", "Naalya E-Trade Renamed"))
        assertTrue(first.dedupeKey != source.propose(snapshot(hour = 19)).single().dedupeKey)
        assertTrue(source.propose(snapshot(quiet = true)).isEmpty())
        targets = emptyList()
        assertTrue(source.propose(snapshot()).isEmpty())
        targets = listOf(co.sanaa.agent.core.work.sources.GroupDestination("wa-origin:group-1", "Naalya E-Trade"))
        enabled = false
        assertTrue(source.propose(snapshot()).isEmpty())
    }

    @Test fun pausedGroupProposesOnlyRecoveryAndDistinctDueTimesDoNotCollide() = runBlocking {
        val group = co.sanaa.agent.core.work.sources.GroupDestination("group", "Test group")
        var paused = true
        var due = 1000L
        val source = co.sanaa.agent.core.work.sources.WhatsAppGroupSource({ true }, { listOf(group) },
            nextDue = { due }, isPaused = { paused })
        val recovery = source.propose(snapshot()).single()
        assertTrue(recovery.payload.getBoolean("read_only"))
        assertTrue(recovery.payload.getBoolean("recovery_check"))
        assertEquals(recovery.dedupeKey, source.propose(snapshot()).single().dedupeKey)
        paused = false
        val promotion = source.propose(snapshot()).single()
        assertFalse(promotion.payload.getBoolean("read_only"))
        assertTrue(recovery.dedupeKey != promotion.dedupeKey)
        due += 1
        assertTrue(promotion.dedupeKey != source.propose(snapshot()).single().dedupeKey)
        due = Long.MAX_VALUE
        assertTrue(source.propose(snapshot()).isEmpty())
    }

    @Test fun groupDestinationBindingHoldsRenamedReusedAndAmbiguousLabels() {
        val binding = co.sanaa.agent.core.work.sources.GroupDestinationBinding
        val destination = co.sanaa.agent.core.work.sources.GroupDestination("group-a", "Sales team")
        assertTrue(binding.matches("group-a", "Sales team", listOf(destination)))
        assertFalse(binding.matches("", "Sales team", listOf(destination)))
        assertFalse(binding.matches("group-a", "Sales team", listOf(destination.copy(name = "Renamed"))))
        assertFalse(binding.matches("group-a", "Sales team", listOf(
            destination.copy(name = "Renamed"),
            co.sanaa.agent.core.work.sources.GroupDestination("group-b", "Sales team"),
        )))
        assertFalse(binding.matches("group-a", "Sales team", listOf(
            destination,
            co.sanaa.agent.core.work.sources.GroupDestination("group-b", "Sales team"),
        )))
    }

    @Test fun heldGroupExcludesOnlyItsOwnJobDuringTheSession() {
        val kinds = mutableSetOf<WorkKind>()
        val keys = mutableSetOf<String>()
        val held = WorkItem("held-group", Domain.WHATSAPP, WorkKind.WA_BROADCAST,
            payload = org.json.JSONObject().put("group_target", "Sales team"),
            baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 0)
        AmaraWorkLoop.isolateAfterOutcome(held, kinds, keys)
        assertEquals(setOf("held-group"), keys)
        assertFalse(WorkKind.WA_BROADCAST in kinds)
        val other = held.copy(dedupeKey = "healthy-group")
        assertFalse(other.dedupeKey in keys)
        WorkQueue(context).use { queue ->
            queue.offer(held)
            queue.offer(other)
            assertEquals("healthy-group", queue.peekBest(System.currentTimeMillis(),
                excludeKinds = kinds, excludeKeys = keys)?.dedupeKey)
        }
    }

    @Test fun groupShopRecoveryRunsBehindGroupSpecificDueAndHoldChecks() {
        fun item(payload: org.json.JSONObject) = WorkItem("group-recovery", Domain.WHATSAPP, WorkKind.WA_BROADCAST,
            payload=payload,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=0)
        assertFalse(WorkExecutor.needsSharedShopRecovery(item(org.json.JSONObject().put("group_target","Sales team"))))
        assertTrue(WorkExecutor.needsSharedShopRecovery(item(org.json.JSONObject().put("run_module",true))))
        val incoming = item(org.json.JSONObject().put("inbound",true)).copy(kind=WorkKind.WA_REPLY_INBOUND)
        assertFalse(WorkExecutor.needsSharedShopRecovery(incoming))
    }

    @Test fun successfulRecoveryDoesNotReopenBreakerFromHistoricalFailureRate() {
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context).use { governor ->
            governor.writableDatabase.execSQL("INSERT INTO kind_breakers(kind, attempts_total, failures_total, consecutive_failures) VALUES ('WA_REPLY_INBOUND', 10, 9, 2)")
            val item = WorkItem("recovered", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 0)
            governor.recordExecution(WorkResult(item, WorkStatus.DONE))
            assertFalse(governor.isKindBreakerOpen(item.kind))
            governor.recordExecution(WorkResult(item, WorkStatus.FAILED))
            assertEquals(0L,governor.getKindBreakerCooldown(item.kind))
            repeat(2) { governor.recordExecution(WorkResult(item, WorkStatus.FAILED)) }
            assertTrue(governor.getKindBreakerCooldown(item.kind) in 1..120_000)
        }
    }

    @Test fun inboundRecoveryIsFastBoundedAndEndsWithOwnerAttention() {
        assertEquals(RecoveryDecision.Requeue(5_000), WorkExecutor.inboundRecovery(1, "chat unavailable"))
        assertEquals(RecoveryDecision.Requeue(20_000), WorkExecutor.inboundRecovery(2, "chat unavailable"))
        assertTrue(WorkExecutor.inboundRecovery(3, "chat unavailable") is RecoveryDecision.Escalate)
    }

    @Test fun customerRepliesRemainAllowedAfterDailyPromotionalCap() {
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context).use { governor ->
            val reply = WorkItem("reply", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 0)
            repeat(40) { governor.recordExecution(WorkResult(reply.copy(dedupeKey = "reply-$it"), WorkStatus.DONE)) }
            assertTrue(governor.isAllowed(reply, 0, 0, snapshot()).allowed)
            assertFalse(governor.isAllowed(reply.copy(kind = WorkKind.WA_BROADCAST), 0, 0, snapshot()).allowed)
        }
    }

    @Test fun inboundCannotBeStarvedByFiftyHigherValueBackgroundItems() {
        WorkQueue(context).use { queue ->
            repeat(60) { queue.offer(WorkItem("background-$it", Domain.INTERNAL, WorkKind.INTERNAL_HEALTH_CHECK,
                baseValueKes = 100000.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 1)) }
            queue.offer(WorkItem("customer", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30))
            assertEquals("customer", queue.peekBest(System.currentTimeMillis())!!.dedupeKey)
        }
    }

    @Test fun queueClaimsRequeuesAndCompletesOneDurableItem() {
        val queue = WorkQueue(context)
        val item = WorkItem("health-1", Domain.INTERNAL, WorkKind.INTERNAL_HEALTH_CHECK,
            baseValueKes = 30.0, urgencyHalfLifeHours = 6.0, estimatedScreenSeconds = 10)
        assertEquals(WorkQueue.OfferResult.ACCEPTED, queue.offer(item))
        assertNotNull(queue.peekBest(System.currentTimeMillis()))
        assertTrue(queue.markInFlight(item.dedupeKey))
        assertNull(queue.peekBest(System.currentTimeMillis()))
        queue.requeue(item.dedupeKey, 0, 1)
        assertEquals(1, queue.peekBest(System.currentTimeMillis())!!.attempt)
        queue.complete(item.dedupeKey)
        assertEquals(0, queue.pendingCount())
        assertEquals(WorkQueue.OfferResult.DEDUPED, queue.offer(item))
        assertNull(queue.peekBest(System.currentTimeMillis()))
    }

    @Test fun inboundWaitsThirtySecondsAndQueuesWakeAtItsDueTime() {
        WorkQueue(context).use { queue ->
            val now = System.currentTimeMillis()
            queue.offer(WorkItem("takeover-test", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                payload = org.json.JSONObject().put("owner_takeover_at", now + 30_000L),
                baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30))
            assertNull(queue.peekBest(now + 29_999L))
            assertEquals(10_000L, queue.nextWakeDelayMillis(now + 20_000L))
            assertNotNull(queue.peekBest(now + 30_000L))
        }
    }

    @Test fun preparedInboundIsClaimableWhileOwnerRetainsTheThirtySecondSendWindow() {
        WorkQueue(context).use { queue ->
            val now=System.currentTimeMillis()
            val sendAt=now+30_000L
            queue.offer(WorkItem("prepare-takeover-test",Domain.WHATSAPP,WorkKind.WA_REPLY_INBOUND,
                payload=org.json.JSONObject().put("inbound",true).put("inbound_observed_at",now)
                    .put("owner_takeover_at",sendAt).put("prepare_during_owner_window",true),
                baseValueKes=300.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=30))
            val candidate=requireNotNull(queue.peekBest(now))
            assertEquals(sendAt,candidate.payload.getLong("owner_takeover_at"))
            assertEquals(30_000L,WhatsAppReplyTiming.remainingOwnerWindow(candidate.payload.getLong("owner_takeover_at"),now))
        }
    }

    @Test fun selectedTikTokContentSurvivesDurableRetry() {
        WorkQueue(context).use { queue ->
            val item = WorkItem("post-binding", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes = 250.0, urgencyHalfLifeHours = 6.0, estimatedScreenSeconds = 120)
            queue.offer(item)
            val payload = org.json.JSONObject().put("listing_id", "product-1").put("caption", "Bound caption")
            assertFalse(queue.bindTikTokPayload(item.dedupeKey, payload))
            assertTrue(queue.markInFlight(item.dedupeKey))
            assertTrue(queue.bindTikTokPayload(item.dedupeKey, payload))
            queue.requeue(item.dedupeKey, 0, 1)
            assertEquals("Bound caption", queue.peekBest(System.currentTimeMillis())!!.payload.getString("caption"))
        }
    }

    @Test fun errorHistoryPersistsRepeatedFailuresWithoutCallingThemResolved() {
        LearningDatabase(context).use { db ->
            val learning = LearningLoop(context, db)
            repeat(2) { learning.recordAction("WA_REPLY_INBOUND", "WHATSAPP", false,
                error = "search_surface: unavailable", atMs = 1000L + it) }
            learning.recordAction("WA_REPLY_INBOUND", "WHATSAPP", true, atMs = 2000)
        }
        LearningDatabase(context).use { db ->
            val errors = LearningLoop(context, db).errorHistory()
            assertEquals(1, errors.size)
            assertEquals(2, errors.first()["count"])
            assertEquals(1001L, errors.first()["lastSeen"])
        }
    }

    @Test fun ownerCanCapOrDisableExistingFailureCooldownWithoutBypassingQuietHours() {
        context.deleteDatabase("amara_safety.db")
        var cap = 5
        SafetyGovernor(context, maxRetryCooldownMinutes = { cap }).use { governor ->
            val now = System.currentTimeMillis()
            governor.writableDatabase.execSQL(
                "INSERT INTO kind_breakers(kind,last_trip_at,cooldown_until) VALUES (?,?,?)",
                arrayOf<Any>(WorkKind.WA_REPLY_INBOUND.name, now, now + 24 * 3_600_000L),
            )
            assertTrue(governor.getKindBreakerCooldown(WorkKind.WA_REPLY_INBOUND) in 1..300_000)
            cap = 0
            assertFalse(governor.isKindBreakerOpen(WorkKind.WA_REPLY_INBOUND))
            val item = WorkItem("quiet-test", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
                requires = setOf(Capability.CONSENT_TIER_2))
            assertFalse(governor.isAllowed(item, 0, 0, snapshot(quiet = true)).allowed)
        }
    }

    @Test fun inactiveForegroundCanYieldButFreshOwnerInteractionWins() {
        assertFalse(OwnerPresenceMonitor.screenIndicatesOwnerActive(true, false,
            foregroundPackage = "com.whatsapp", foregroundIdle = true))
        assertTrue(OwnerPresenceMonitor.screenIndicatesOwnerActive(true, false,
            recentHumanInteraction = true, foregroundPackage = "com.whatsapp", foregroundIdle = true))
    }

    @Test fun ownerCadenceRunsOutsideEveningWindowButHonorsQuietHours() = runBlocking {
        val source = TikTokWorkSource(enabled = { true }, intervalMinutes = { 30 })
        assertTrue(source.propose(snapshot(hour = 10)).any { it.kind == WorkKind.TIKTOK_POST_PUBLISH })
        assertFalse(source.propose(snapshot(hour = 10, quiet = true)).any { it.kind == WorkKind.TIKTOK_POST_PUBLISH })
    }

    @Test fun savedSokoTikTokCommandIsRecognizedWithoutMatchingUnrelatedRequests() {
        assertTrue(AutonomyController.isSokoTikTokPostCommand("Post a Soko product on TikTok"))
        assertTrue(AutonomyController.isSokoTikTokPostCommand("Promote Soko services on TikTok"))
        assertFalse(AutonomyController.isSokoTikTokPostCommand("Read my TikTok analytics"))
        assertFalse(AutonomyController.isSokoTikTokPostCommand("Post a WhatsApp status"))
        assertTrue(AutonomyController.isYouTubeShortPostCommand("Post the latest verified TikTok ad to YouTube Shorts now"))
        assertTrue(AutonomyController.isYouTubeShortPostCommand("Cross-post it as a YouTube Short"))
        assertFalse(AutonomyController.isYouTubeShortPostCommand("Check YouTube analytics"))
        assertFalse(AutonomyController.isYouTubeShortPostCommand("Prepare a TikTok draft"))
        assertTrue(AutonomyController.isTikTokCommunityCommand("Engage with the TikTok community now"))
        assertTrue(AutonomyController.isTikTokCommunityCommand("Check TikTok community engagement"))
        assertFalse(AutonomyController.isTikTokCommunityCommand("Read my TikTok analytics"))
        assertFalse(AutonomyController.isTikTokCommunityCommand("Post a Soko product on TikTok"))
    }

    @Test fun disablingAChannelRemovesOnlyItsPendingWork() {
        val queue = WorkQueue(context)
        val whatsapp = WorkItem(
            "wa:disable-test", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 30.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 10,
        )
        val internal = WorkItem(
            "internal:disable-test", Domain.INTERNAL, WorkKind.INTERNAL_HEALTH_CHECK,
            baseValueKes = 30.0, urgencyHalfLifeHours = 6.0, estimatedScreenSeconds = 10,
        )
        queue.offer(whatsapp)
        queue.offer(internal)

        assertEquals(1, queue.cancelPending(setOf(WorkKind.WA_REPLY_INBOUND)))
        assertTrue(queue.allPending().none { it.dedupeKey == whatsapp.dedupeKey })
        assertTrue(queue.allPending().any { it.dedupeKey == internal.dedupeKey })
    }

    @Test fun supervisedCanaryCannotSurviveAsRecurringAutonomousWork() {
        val queue = WorkQueue(context)
        queue.offer(WorkItem(
            "owner-canary", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            payload = org.json.JSONObject().put("owner_canary", true),
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
        ))
        assertEquals(1, queue.cancelPendingOwnerCanaries())
        queue.offer(WorkItem(
            "regular-post", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
        ))
        assertEquals(listOf("regular-post"), queue.allPending().map { it.dedupeKey })
    }

    @Test fun periodicWorkKeepsOnlyTheNewestPendingOpportunity() {
        val queue = WorkQueue(context)
        repeat(4) { bucket ->
            queue.offer(WorkItem(
                "tiktok-post-$bucket", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
            ))
        }
        assertEquals(listOf("tiktok-post-3"), queue.allPending().map { it.dedupeKey })
    }

    @Test fun backlogCompactionPreservesDistinctQuestionsAndHoldsTransportNotifications() {
        val queue = WorkQueue(context)
        fun inbound(key: String, conversation: String, message: String) = WorkItem(
            key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            payload = org.json.JSONObject().put("conversation", conversation).put("conversation_identity", "origin:$conversation").put("message", message),
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45,
        )
        queue.offer(inbound("a1", "Customer A", "first"))
        queue.offer(inbound("b1", "Customer B", "only"))
        queue.offer(inbound("a2", "Customer A", "latest"))

        // Simulate unsafe legacy rows produced before notification filtering existed.
        queue.writableDatabase.execSQL(
            "INSERT INTO work_items (dedupe_key, domain, kind, payload, base_value_kes, urgency_half_life_hours, estimated_screen_seconds, created_at, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING')",
            arrayOf("legacy-transport", Domain.WHATSAPP.name, WorkKind.WA_REPLY_INBOUND.name,
                org.json.JSONObject().put("conversation", "WhatsApp").put("message", "Sending file").toString(),
                "100", "1", "45", System.currentTimeMillis().toString()),
        )
        queue.compactPendingBacklog()

        assertEquals(setOf("a1", "a2", "b1"), queue.allPending().map { it.dedupeKey }.toSet())
    }

    @Test fun lockedOrSleepingPhoneIsAvailableForAutonomousWork() {
        assertFalse(OwnerPresenceMonitor.screenIndicatesOwnerActive(interactive = false, deviceLocked = true))
        assertFalse(OwnerPresenceMonitor.screenIndicatesOwnerActive(interactive = true, deviceLocked = true))
        assertFalse(OwnerPresenceMonitor.screenIndicatesOwnerActive(
            interactive = true, deviceLocked = false, foregroundPackage = "co.sanaa.agent"))
        assertTrue(OwnerPresenceMonitor.screenIndicatesOwnerActive(
            interactive = true, deviceLocked = false, foregroundPackage = "com.whatsapp"))
        assertTrue(OwnerPresenceMonitor.screenIndicatesOwnerActive(
            interactive = true, deviceLocked = false, recentHumanInteraction = true,
            foregroundPackage = "co.sanaa.agent"))
    }

    @Test fun blockedPublicationDoesNotPreemptCommunityButReadyCustomerDoes() {
        val queue = WorkQueue(context)
        queue.offer(WorkItem("blocked-post", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 90))
        assertTrue(queue.hasReadyCustomerOrPost())
        assertFalse(queue.hasReadyCustomerOrPost(kindAllowed = { it != WorkKind.TIKTOK_POST_PUBLISH }))
        val hold=co.sanaa.agent.core.CreativeQualityHold(context)
        hold.holdForReview()
        assertFalse(queue.hasReadyCustomerOrPost(kindAllowed=hold::allowsPriority))
        queue.offer(WorkItem("ready-customer", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30))
        assertTrue(queue.hasReadyCustomerOrPost(kindAllowed = { it != WorkKind.TIKTOK_POST_PUBLISH }))
        assertTrue(queue.hasReadyCustomerOrPost(kindAllowed=hold::allowsPriority))
        queue.close()
    }

    @Test fun automationForegroundDoesNotMasqueradeAsOwnerButTouchStillWins() {
        assertFalse(OwnerPresenceMonitor.screenIndicatesOwnerActive(
            interactive = true, deviceLocked = false, foregroundPackage = "com.zhiliaoapp.musically",
            automationOwnsForeground = true))
        assertTrue(OwnerPresenceMonitor.screenIndicatesOwnerActive(
            interactive = true, deviceLocked = false, foregroundPackage = "com.zhiliaoapp.musically",
            automationOwnsForeground = true, recentHumanInteraction = true))
    }

    @Test fun alwaysOnInboundGetsNightBudgetButStillRespectsOwnerAndLowBattery() {
        val budgeter = PhoneTimeBudgeter(context)
        val item = WorkItem("night-reply", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45,
            requires = setOf(Capability.SCREEN, Capability.CONSENT_TIER_2),
            payload = org.json.JSONObject().put("owner_always_on", true))
        assertNotNull(budgeter.requestSession(snapshot(hour = 23, quiet = true), item))
        assertNull(budgeter.requestSession(snapshot(hour = 23, ownerActive = true), item))
        assertNull(budgeter.requestSession(snapshot(hour = 23).copy(batteryPercent = 15), item))
        assertNotNull(budgeter.requestSession(snapshot(hour = 23).copy(batteryPercent = 16), item))
        assertNotNull(budgeter.requestSession(snapshot(hour = 23).copy(batteryPercent = 19), item))
        assertNotNull(budgeter.requestSession(snapshot(hour = 23).copy(batteryPercent = 20), item))
        assertNotNull(budgeter.requestSession(snapshot(hour = 23), item.copy(payload = org.json.JSONObject())))
        assertNull(budgeter.requestSession(snapshot(hour = 23, quiet = true), item.copy(payload = org.json.JSONObject())))
    }

    @Test fun warmPhoneWithHalfBatteryCanFitAShortReplyButKeepsThermalLimits() {
        val budgeter = PhoneTimeBudgeter(context)
        val reply = WorkItem("warm-reply", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes=100.0, urgencyHalfLifeHours=1.0, estimatedScreenSeconds=45,
            requires=setOf(Capability.SCREEN))
        val world = snapshot(hour=12).copy(batteryPercent=46, thermalState=ThermalState.WARM)
        assertEquals(120,budgeter.requestSession(world,reply)?.maxDurationSeconds)
        assertNull(budgeter.requestSession(world,reply.copy(estimatedScreenSeconds=240)))
        assertNull(budgeter.requestSession(world.copy(thermalState=ThermalState.HOT),reply))
        assertNull(budgeter.requestSession(world.copy(ownerActive=true),reply))
    }

    @Test fun inboundReplyGetsSmallReserveAfterNormalBudgetIsSpent() {
        val budgeter = PhoneTimeBudgeter(context) { 10 }
        val reply = WorkItem("reserve-reply", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
            requires = setOf(Capability.SCREEN, Capability.CONSENT_TIER_2))
        assertNotNull(budgeter.requestSession(snapshot().copy(screenMinutesUsedToday = 10), reply))
        val broadcast = reply.copy(dedupeKey = "reserve-broadcast", kind = WorkKind.WA_BROADCAST)
        assertNull(budgeter.requestSession(snapshot().copy(screenMinutesUsedToday = 10), broadcast))
    }

    @Test fun exhaustedScreenCounterDoesNotBlockInternalHealth() {
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context).use { governor ->
            val screen = WorkItem("used-budget", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 60,
                requires = setOf(Capability.SCREEN))
            governor.recordExecution(WorkResult(screen, WorkStatus.DONE, screenSecondsUsed = 90 * 60))
            assertFalse(governor.isAllowed(screen, 0, 0, snapshot()).allowed)
            assertTrue(governor.isAllowed(screen.copy(kind = WorkKind.INTERNAL_HEALTH_CHECK,
                requires = emptySet()), 0, 0, snapshot()).allowed)
        }
    }

    @Test fun activeSessionStopsWhenPhoneBecomesHotOrLowOnBattery() {
        assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(thermalState = ThermalState.HOT)))
        val ownerCanary = WorkItem(
            "owner-canary", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
            payload = org.json.JSONObject().put("owner_canary", true),
            baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 120,
        )
        assertFalse(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(thermalState = ThermalState.HOT), ownerCanary))
        val directOwnerCommand = ownerCanary.copy(
            dedupeKey = "owner-command",
            payload = org.json.JSONObject().put("owner_command", true),
        )
        assertFalse(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(thermalState = ThermalState.HOT), directOwnerCommand))
        assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(batteryPercent = 15)))
        assertTrue(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(batteryPercent = 15), ownerCanary))
        assertFalse(AmaraWorkLoop.shouldStopForDeviceHealth(snapshot().copy(batteryPercent = 16)))
    }

    @Test fun colorOsAggregateThermalNoiseDoesNotReplaceBatterySafety() {
        assertEquals(ThermalState.NORMAL, AmaraWorkLoop.batteryThermalState(355))
        assertEquals(ThermalState.WARM, AmaraWorkLoop.batteryThermalState(410))
        assertEquals(ThermalState.HOT, AmaraWorkLoop.batteryThermalState(450))
    }

    @Test fun failuresInOneKindDoNotDisableUnattemptedWhatsappReplies() {
        val governor = SafetyGovernor(context)
        repeat(10) { index ->
            val failed = WorkItem(
                "jiji-failure-$index", Domain.INTERNAL, WorkKind.JIJI_SCRAPE,
                baseValueKes = 100.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
            )
            governor.recordExecution(WorkResult(
                failed, WorkStatus.FAILED,
                failure = FailureInfo(FailureClass.UI_MISMATCH, "fixture"),
            ))
        }
        val whatsapp = WorkItem(
            "wa-new", Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
            baseValueKes = 300.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 45,
        )
        assertTrue(governor.isAllowed(whatsapp, 0, 0, snapshot()).allowed)
    }

    @Test fun oneBrokenWhatsappConversationDoesNotDelayAnotherCustomer() {
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context).use { governor ->
            fun reply(key: String, identity: String) = WorkItem(
                key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                payload = org.json.JSONObject().put("inbound", true)
                    .put("conversation_identity", identity).put("conversation", identity),
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
            )
            val broken = reply("broken-a", "origin-a")
            repeat(3) { governor.recordExecution(WorkResult(broken, WorkStatus.FAILED)) }
            assertFalse(governor.isAllowed(broken, 0, 0, snapshot()).allowed)
            assertTrue(governor.isAllowed(reply("healthy-b", "origin-b"), 0, 0, snapshot()).allowed)
        }
    }

    @Test fun newerQuestionDoesNotCloseAnUnansweredReviewOrUncertainReceipt() {
        WorkQueue(context).use { queue ->
            fun inbound(key: String, at: Long) = WorkItem(
                key, Domain.WHATSAPP, WorkKind.WA_REPLY_INBOUND,
                payload = org.json.JSONObject().put("inbound", true)
                    .put("conversation_identity", "origin-a").put("conversation", "Customer")
                    .put("message", "Question $at").put("inbound_message_at", at),
                baseValueKes = 1.0, urgencyHalfLifeHours = 1.0, estimatedScreenSeconds = 30,
            )
            val navigation = inbound("navigation-failed", 100)
            queue.offer(navigation)
            queue.requireReview(navigation,
                "Originating WhatsApp conversation could not be verified: route expired")
            queue.offer(inbound("newer-question", 200))
            queue.readableDatabase.rawQuery(
                "SELECT status,payload FROM work_items WHERE dedupe_key=?", arrayOf(navigation.dedupeKey),
            ).use {
                assertTrue(it.moveToFirst())
                assertEquals("NEEDS_REVIEW", it.getString(0))
                assertEquals("Originating WhatsApp conversation could not be verified: route expired",
                    org.json.JSONObject(it.getString(1)).getString("review_reason"))
            }

            val uncertain = inbound("timeout-uncertain", 300)
            queue.offer(uncertain)
            queue.requireReview(uncertain,
                "Task exceeded its time budget; saved for review. Any external effect is unproven and must not be blindly retried.")
            queue.offer(inbound("latest-question", 400))
            queue.readableDatabase.rawQuery(
                "SELECT status FROM work_items WHERE dedupe_key=?", arrayOf(uncertain.dedupeKey),
            ).use { assertTrue(it.moveToFirst()); assertEquals("NEEDS_REVIEW", it.getString(0)) }
        }
    }

    @Test fun allDayAutopilotCanEnrollOnlyTrustedDirectInboundChats() {
        assertTrue(HumanConversationEngine.shouldEnrollTrustedInbound(true, true, false))
        assertFalse(HumanConversationEngine.shouldEnrollTrustedInbound(false, true, false))
        assertFalse(HumanConversationEngine.shouldEnrollTrustedInbound(true, false, false))
        assertFalse(HumanConversationEngine.shouldEnrollTrustedInbound(true, true, true))
    }

    @Test fun uiMismatchRecoveryIsBoundedAndEscalatesOnThirdAttempt() {
        assertTrue(WorkExecutor.recoveryFor(FailureClass.UI_MISMATCH, "selector drift", 1) is RecoveryDecision.Requeue)
        assertTrue(WorkExecutor.recoveryFor(FailureClass.UI_MISMATCH, "selector drift", 2) is RecoveryDecision.Requeue)
        val terminal = WorkExecutor.recoveryFor(FailureClass.UI_MISMATCH, "selector drift", 3)
        assertTrue(terminal is RecoveryDecision.Escalate)
        assertEquals("selector drift", (terminal as RecoveryDecision.Escalate).reason)
    }

    @Test fun unscopedReportedSuccessesCannotCreateLearningAuthority() {
        val learning = LearningLoop(context, LearningDatabase(context))
        assertTrue(learning.generateSummary().contains("No production improvement score is available"))
        val base = java.time.ZonedDateTime.now().withHour(10).withMinute(0).withSecond(0).withNano(0)
        repeat(3) { day ->
            learning.recordAction(
                actionType = "JIJI_SCRAPE",
                domain = "INTERNAL",
                success = true,
                screenSeconds = 45,
                atMs = base.minusDays(day.toLong()).toInstant().toEpochMilli(),
            )
            learning.recordAction(
                actionType = "TIKTOK_POST_PUBLISH",
                domain = "TIKTOK",
                success = true,
                atMs = base.minusDays(day.toLong()).toInstant().toEpochMilli(),
            )
        }

        val suggestions = learning.routineSuggestions()
        assertTrue(suggestions.isEmpty())
        assertEquals(3, learning.getActionStats("JIJI_SCRAPE").total)
        assertEquals(3, learning.getActionStats("TIKTOK_POST_PUBLISH").total)
        learning.logImprovement("SYSTEM", "INIT", null, "Startup", "App startup", "system")
        learning.recordPattern("TIMING_V2", "unscoped", "reported timing", 0.99)
        val summary = learning.generateSummary()
        assertTrue(summary.contains("Historical Observation Summary"))
        assertTrue(summary.contains("not verified delivery"))
        assertTrue(summary.contains("confidence is uncalibrated"))
        assertTrue(summary.contains("benefit not evaluated"))
        assertFalse(summary.contains("99% confidence"))
        assertFalse(summary.contains("Recent Self-Improvements"))
    }

    @Test fun expiredLeaseCanBeRecoveredAndStaleWorkIsActuallyDeleted() {
        val queue = WorkQueue(context)
        val now = System.currentTimeMillis()
        val leased = WorkItem("lease", Domain.INTERNAL, WorkKind.INTERNAL_HEALTH_CHECK,
            baseValueKes = 30.0, urgencyHalfLifeHours = 6.0, estimatedScreenSeconds = 10)
        queue.offer(leased)
        assertTrue(queue.markInFlight(leased.dedupeKey, leaseMs = 1))
        queue.writableDatabase.execSQL("UPDATE work_items SET in_flight_until = ? WHERE dedupe_key = ?", arrayOf((now - 1).toString(), leased.dedupeKey))
        assertNotNull(queue.peekBest(now))

        val stale = WorkItem("stale", Domain.INTERNAL, WorkKind.INTERNAL_RECONCILIATION,
            baseValueKes = 100.0, urgencyHalfLifeHours = 24.0, estimatedScreenSeconds = 30,
            createdAt = now - 49L * 3_600_000L)
        queue.offer(stale)
        queue.writableDatabase.execSQL("UPDATE work_items SET created_at = ? WHERE dedupe_key = ?", arrayOf(stale.createdAt.toString(), stale.dedupeKey))
        assertEquals(1, queue.expireStale(now))
    }

    @Test fun followUpSourceHonorsSettingsAndProducesExecutorInput() = runBlocking {
        val chats = ChatStore(context)
        chats.updateSummary("Customer One", "Asked about the verified blue item.", "DISCOVERY")
        chats.writableDatabase.execSQL("UPDATE chat_summaries SET last_activity = 0 WHERE chat_key = ?", arrayOf("Customer One"))

        val disabled = WhatsAppFollowUpSource(chats, enabled = { false })
        assertTrue(disabled.propose(snapshot()).isEmpty())

        val coverage=co.sanaa.agent.core.ClientInquiryCoverage(context)
        val chatKey="12:34:wa-origin:client"
        chats.updateSummary(chatKey,"Asked about the verified blue item.","DISCOVERY")
        val leadAt=System.currentTimeMillis()-5*3_600_000L
        coverage.observed(chatKey,"12:34","fresh-business-inbound",leadAt,leadAt)
        coverage.answered(chatKey,"The blue item is 20,000.",leadAt)
        val enabled = WhatsAppFollowUpSource(chats, enabled = { true }, coverage=coverage,shopScope={"12:34"})
        val item = enabled.propose(snapshot()).single {it.kind==WorkKind.WA_FOLLOWUP}
        assertEquals(WorkKind.WA_FOLLOWUP, item.kind)
        assertEquals(chatKey, item.payload.getString("target"))
        assertTrue(item.payload.getString("summary").isNotBlank())
        assertTrue(Capability.GROQ in item.requires)
    }

    @Test fun publishingAndBroadcastSourcesHonorOwnerSwitches() = runBlocking {
        assertTrue(TikTokWorkSource(enabled = { false }).propose(snapshot(hour = 18)).isEmpty())
        val tiktok = TikTokWorkSource(enabled = { true }, intervalMinutes = { 30 })
            .propose(snapshot(hour = 18))
        assertTrue(tiktok.any { it.kind == WorkKind.TIKTOK_POST_PUBLISH })
        val peakOnly = TikTokWorkSource(enabled = { true }, intervalMinutes = { 10 })
            .propose(snapshot(hour = 3, quiet = true))
        assertFalse(peakOnly.any { it.kind == WorkKind.TIKTOK_POST_PUBLISH })
        val ownerAlwaysOn = TikTokWorkSource(
            enabled = { true }, intervalMinutes = { 10 }, alwaysOn = { true }, commentsEnabled = { false },
        ).propose(snapshot(hour = 3))
        assertTrue(ownerAlwaysOn.any { it.kind == WorkKind.TIKTOK_POST_PUBLISH })
        assertTrue(ownerAlwaysOn.first { it.kind == WorkKind.TIKTOK_POST_PUBLISH }.payload.getBoolean("owner_always_on"))
        assertFalse(ownerAlwaysOn.any { it.kind == WorkKind.TIKTOK_COMMENT_REPLY })

        val nowHour = LocalTime.now().hour
        val disabled = InternalSource(morningBroadcastEnabled = { false }, broadcastTime = { "%02d:00".format(nowHour) })
        assertFalse(disabled.propose(snapshot(hour = nowHour)).any { it.kind == WorkKind.WA_BROADCAST })
        val enabled = InternalSource(morningBroadcastEnabled = { true }, broadcastTime = { "%02d:00".format(nowHour) })
        assertTrue(enabled.propose(snapshot(hour = nowHour)).any { it.kind == WorkKind.WA_BROADCAST })
    }

    @Test fun tiktokSelectionRandomizesFreshProductsAndKeepsARepeatGap() {
        fun listing(id: String, title: String) = co.sanaa.agent.api.SokoListing(
            id, title, "", 1_000, "", 1, 0, 1, "https://example.test/$id.jpg", org.json.JSONObject().put("slug", "product-$id"),
        )
        val products = listOf(listing("1", "One"), listing("2", "Two"), listing("3", "Three"), listing("4", "Four"))
        val fresh = WorkExecutor.selectTikTokListing(products, listOf("One", "Two")) { size -> size - 1 }
        assertEquals("Four", fresh?.title)

        val recycled = WorkExecutor.selectTikTokListing(products, listOf("One", "Two", "Three", "Four")) { 0 }
        assertTrue(recycled?.title != "One")
        // New receipts use stable listing IDs; legacy title receipts remain understood.
        val byId = WorkExecutor.selectTikTokListing(products, listOf("1", "2")) { 0 }
        assertEquals("Three", byId?.title)
        // Trend evidence may influence recycling only after the full cycle and cannot
        // bypass the rolling repeat gap (newest IDs are 1 and 2 here).
        val trend = WorkExecutor.selectTikTokListing(products, listOf("1", "2", "3", "4"), setOf("1", "3")) { 0 }
        assertEquals("Three", trend?.title)
        assertNull(WorkExecutor.selectTikTokListing(products.map { it.copy(imageUrl = null) }, emptyList()))
    }

    @Test fun sokoAuditFindingsBecomeGroundedDeduplicatedWork() {
        val discovered = SokoWorkDiscovery.fromAlerts(listOf(
            SokoAlert("Low stock", "Receipt Paper", "Receipt Paper • Stock 1 • Reorder at 5"),
            SokoAlert("Order", "Order 20260903-42", "Customer One"),
            SokoAlert("Booking", "Logo design", "Customer Two"),
        ))

        assertEquals(listOf(WorkKind.SOKO_RESTOCK_DRAFT, WorkKind.SOKO_ORDER_CONFIRM), discovered.map { it.kind })
        assertEquals("Receipt Paper", discovered[0].payload.getString("product"))
        assertEquals("20260903-42", discovered[1].payload.getString("order_id"))
        assertTrue(discovered.map { it.dedupeKey }.distinct().size == discovered.size)
    }

    @Test fun repeatedOfferingSyncReplacesCachedRowInsteadOfDuplicatingIt() {
        val chats = ChatStore(context)
        chats.storeOffering("PRODUCT", "Receipt Paper", 10_000, null, 1, null, false, "old", "Soko Terminal")
        chats.storeOffering("PRODUCT", "receipt paper", 12_000, null, 1, null, false, "fresh", "Soko Terminal")

        val count = chats.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM offerings WHERE type='PRODUCT' AND name = ? COLLATE NOCASE",
            arrayOf("Receipt Paper"),
        ).use { cursor -> cursor.moveToFirst(); cursor.getInt(0) }
        assertEquals(1, count)
        assertTrue(chats.getProducts().single().contains("12000"))
    }

    @Test fun jijiParserMatchesTheInstalledUgandaCardOrder() {
        val scraper = JijiScraper(context, MarketDatabase(context), AccessibilityActions(context))
        val screen = WhatsAppScreenSnapshot(
            packageName = JijiScraper.PACKAGE_JIJI,
            visibleText = listOf(
                "Found 6,505 ads",
                "ENTERPRISE",
                "USh 340,000",
                "Barcode Label Printer Xb 370",
                "Kampala, Central Division • Thermal Printer • Brand New",
                "Popular",
                "Yosiah Ofumbi",
            ),
            signature = "jiji-printers",
        )

        val listing = scraper.parseListingsFromScreen(screen, "Printers & Scanners").single()
        assertEquals("Barcode Label Printer Xb 370", listing.title)
        assertEquals(340_000, listing.priceUgx)
        assertEquals("Yosiah Ofumbi", listing.sellerName)
        assertTrue(listing.listingKey.startsWith("jiji:"))
    }

    @Test fun postingAllowanceSurvivesOtherWorkButHonorsHealthAndItsOwnLimit() {
        context.deleteDatabase("amara_safety.db")
        SafetyGovernor(context, maxDailyScreenMinutes = { 90 }, tikTokPostingMinutes = { 8 }).use { governor ->
            val post = WorkItem("reserved-post", Domain.TIKTOK, WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=10.0, urgencyHalfLifeHours=1.0, estimatedScreenSeconds=120,
                requires=setOf(Capability.SCREEN), payload=org.json.JSONObject().put("owner_always_on", true))
            val other=post.copy(kind=WorkKind.SOKO_AUDIT)
            governor.recordExecution(WorkResult(other, WorkStatus.DONE, screenSecondsUsed=5400))
            val world=snapshot().copy(screenMinutesUsedToday=90)
            val budgeter=PhoneTimeBudgeter(context, tikTokRemainingSeconds=governor::tikTokPostingSecondsRemaining)
            assertNotNull(budgeter.requestSession(world,post))
            assertNull(budgeter.requestSession(world,other))
            assertTrue(governor.isAllowed(post,0,0,world).allowed)
            assertFalse(governor.isAllowed(other,0,0,world).allowed)
            assertNull(budgeter.requestSession(world.copy(batteryPercent=15),post))
            assertNotNull(budgeter.requestSession(world.copy(thermalState=ThermalState.HOT),post))
            governor.recordExecution(WorkResult(post,WorkStatus.FAILED,screenSecondsUsed=360))
            assertEquals(120,governor.tikTokPostingSecondsRemaining())
            assertNull(budgeter.requestSession(world,post))
            assertFalse(governor.isAllowed(post,0,0,world).allowed)
        }
    }
    @Test fun olderScheduledGroupCannotStarveItselfAndTheOriginalFeedPublication() {
        WorkQueue(context).use { queue ->
            val original=WorkItem("tiktok-due-original",Domain.TIKTOK,WorkKind.TIKTOK_POST_PUBLISH,
                baseValueKes=1.0,urgencyHalfLifeHours=6.0,estimatedScreenSeconds=60,
                requires=setOf(Capability.SCREEN),riskTier=RiskTier.MEDIUM)
            val group=WorkItem("group-due-original",Domain.WHATSAPP,WorkKind.WA_BROADCAST,
                org.json.JSONObject().put("group_id","saved-id").put("group_target","Exact group"),
                baseValueKes=1.0,urgencyHalfLifeHours=8.0,estimatedScreenSeconds=30,
                requires=setOf(Capability.SCREEN),riskTier=RiskTier.LOW)
            queue.offer(group);queue.offer(original)
            // Reproduce the native queue: the due group was created before the feed post.
            queue.writableDatabase.execSQL("UPDATE work_items SET created_at=? WHERE dedupe_key=?",
                arrayOf(System.currentTimeMillis()-1000,group.dedupeKey))
            val first=queue.peekBest(System.currentTimeMillis())!!
            assertEquals(group.dedupeKey,first.dedupeKey)
            assertFalse(AtomicWorkPriority.yieldsToPublication(first,true))
            val publication=queue.peekBest(System.currentTimeMillis(),excludeKeys=setOf(first.dedupeKey))!!
            assertEquals(original.dedupeKey,publication.dedupeKey)
            assertFalse(AtomicWorkPriority.yieldsToPublication(publication,true))
            val readOnly=group.copy(payload=org.json.JSONObject(group.payload.toString()).put("read_only",true))
            assertTrue(AtomicWorkPriority.yieldsToPublication(readOnly,true))
            assertEquals(2,queue.allPending().size)
            assertEquals(group.payload.toString(),queue.boundPayload(group.dedupeKey).toString())
            for(key in listOf(group.dedupeKey,original.dedupeKey)) {
                assertEquals("PENDING",queue.readableDatabase.rawQuery("SELECT status FROM work_items WHERE dedupe_key=?",arrayOf(key)).use { it.moveToFirst();it.getString(0) })
                assertEquals(0L,queue.readableDatabase.rawQuery("SELECT not_before FROM work_items WHERE dedupe_key=?",arrayOf(key)).use { it.moveToFirst();it.getLong(0) })
            }
        }
    }
    @Test fun scheduledGroupsAndStatusRemainPublicationsAndCustomerRepliesKeepPriority() {
        for(kind in listOf(WorkKind.WA_BROADCAST,WorkKind.WA_REPLY_INBOUND,WorkKind.TIKTOK_POST_PUBLISH,
            WorkKind.TIKTOK_STORY_PUBLISH,WorkKind.YOUTUBE_SHORT_PUBLISH)) {
            val item=WorkItem("preserved",Domain.WHATSAPP,kind,baseValueKes=1.0,
                urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1,requires=setOf(Capability.SCREEN))
            assertFalse(AtomicWorkPriority.yieldsToPublication(item,true))
        }
    }
    @Test fun deferredOptionalWorkBecomesSelectableAfterPublicationWithoutMovingItsClock() {
        WorkQueue(context).use { queue ->
            val optional=WorkItem("research-original",Domain.TIKTOK,WorkKind.TIKTOK_COMMENT_REPLY,
                baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1,requires=setOf(Capability.SCREEN))
            queue.offer(optional)
            assertTrue(AtomicWorkPriority.yieldsToPublication(optional,true))
            assertFalse(AtomicWorkPriority.yieldsToPublication(optional,true,publicationAdmissible=false))
            assertFalse(AtomicWorkPriority.yieldsToPublication(optional,false))
            assertEquals(optional.dedupeKey,queue.peekBest(System.currentTimeMillis())?.dedupeKey)
            assertEquals(optional.payload.toString(),queue.boundPayload(optional.dedupeKey).toString())
            assertFalse(AtomicWorkPriority.yieldsToPublication(optional.copy(requires=emptySet()),true))
        }
    }
}
