package co.sanaa.agent.workers

import android.content.Context
import androidx.work.*
import co.sanaa.agent.core.AgentRuntime
import co.sanaa.agent.core.CommandExecutor
import co.sanaa.agent.core.NativeBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import co.sanaa.agent.core.ScheduleCalculator
import co.sanaa.agent.core.ScheduleCodec
import co.sanaa.agent.core.DeviceAvailabilityGuard
import co.sanaa.agent.core.QuietHoursPolicy

abstract class AgentWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    protected val runtime = AgentRuntime.get(context)
    protected suspend fun guarded(block: suspend () -> Boolean): Result = withContext(Dispatchers.IO) {
        runtime.queue.withExclusiveDeviceAction {
            runCatching { if (block()) Result.success() else Result.retry() }.getOrElse { Result.retry() }
        }
    }
}

class MorningBroadcastWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("morning_broadcast_due", ""))
        AgentWorkScheduler.scheduleMorning(applicationContext, runtime.config.broadcastTime)
        return Result.success()
    }
}
class ConversationPollWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("conversation_poll_due", ""))
        return Result.success()
    }
}
class ListingIntelligenceWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("listing_audit_due", ""))
        return Result.success()
    }
}

class OwnerCommandWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!co.sanaa.agent.core.OwnerPower(applicationContext).isOn()) return Result.retry()
        val command = inputData.getString(COMMAND).orEmpty()
        val contactName = inputData.getString(CONTACT_NAME).orEmpty()
        val contactPhone = inputData.getString(CONTACT_PHONE).orEmpty()
        if (command.isBlank()) return Result.failure()
        return runCatching { CommandExecutor(applicationContext).execute(command, contactName, contactPhone) }
            .fold({ if (it.success) Result.success() else Result.failure() }, { Result.failure() })
    }

    companion object {
        const val COMMAND = "command"
        const val CONTACT_NAME = "contact_name"
        const val CONTACT_PHONE = "contact_phone"
    }
}

class ScheduledCommandWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val runtime = AgentRuntime.get(applicationContext).awaitReady()
        val taskId = inputData.getLong(TASK_ID, -1L)
        val task = runtime.memory.recurringTask(taskId) ?: return Result.failure()
        if (!task.enabled) return Result.success()
        val occurrenceKey = "recurring:${task.id}:${task.nextRunAt}"
        runtime.workQueue.offer(co.sanaa.agent.core.work.WorkItem(
            dedupeKey = occurrenceKey,
            domain = co.sanaa.agent.core.work.Domain.INTERNAL,
            kind = co.sanaa.agent.core.work.WorkKind.OWNER_SCHEDULED_COMMAND,
            payload = org.json.JSONObject().put("task_id", task.id).put("task_text", task.taskText),
            baseValueKes = co.sanaa.agent.core.work.WorkScorer.defaultBaseValue(co.sanaa.agent.core.work.WorkKind.OWNER_SCHEDULED_COMMAND),
            urgencyHalfLifeHours = co.sanaa.agent.core.work.WorkScorer.defaultHalfLife(co.sanaa.agent.core.work.WorkKind.OWNER_SCHEDULED_COMMAND),
            estimatedScreenSeconds = co.sanaa.agent.core.work.WorkScorer.defaultScreenSeconds(co.sanaa.agent.core.work.WorkKind.OWNER_SCHEDULED_COMMAND),
            requires = setOf(co.sanaa.agent.core.work.Capability.SCREEN, co.sanaa.agent.core.work.Capability.NETWORK, co.sanaa.agent.core.work.Capability.GROQ),
            riskTier = co.sanaa.agent.core.work.WorkScorer.defaultRiskTier(co.sanaa.agent.core.work.WorkKind.OWNER_SCHEDULED_COMMAND),
        ))
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_schedule_due", occurrenceKey))
        return Result.success()
    }

    companion object { const val TASK_ID = "recurring_task_id" }
}
class FollowUpWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("follow_up_due", ""))
        return Result.success()
    }
}
class MeetingReminderWakeWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.awaitReady().workLoop.wake(
            co.sanaa.agent.core.work.WakeReason.ExternalEvent("meeting_reminder_due", inputData.getString("commitment_id").orEmpty()),
        )
        return Result.success()
    }
}
class HealthWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        if(co.sanaa.agent.core.UiStartupWindow.active()) return Result.retry()
        // Inspect independently of the queue we are monitoring, including offline.
        runtime.awaitReady()
        co.sanaa.agent.core.GroupPromotionHealth.observe(runtime)
        runtime.health.run()
        // Background health must not compete with an admitted screen action.
        // A busy device is a normal deferral until the next health window.
        val cleanup = runtime.queue.withExclusiveDeviceAction {
            if(!runtime.workLoop.idleForQuietMaintenance()) null else
                co.sanaa.agent.actions.BoundMediaCleanupPolicy(applicationContext.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified()
        }
        if(cleanup!=null) runtime.evaluation.record("verified_media_cleanup", fields = org.json.JSONObject(cleanup))
        runtime.awaitReady().workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("health_check_due", ""))
        return Result.success()
    }
}

class NightlyDoctorWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        val runtime = AgentRuntime.get(applicationContext).awaitReady()
        val result = co.sanaa.agent.core.work.NightlyDoctorCleanup(applicationContext).run(runtime)
        if (result.ran) runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("nightly_doctor_complete", ""))
        return if(co.sanaa.agent.core.work.MaintenanceReadiness.shouldRetry(result)) Result.retry() else Result.success()
    }
}

/** Opt-in, read-only shop inspection. It never edits or communicates externally. */
class ReadOnlyShopAuditWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!runtime.config.proactiveReadOnlyAudits) return Result.success()
        val quiet = QuietHoursPolicy.parse(runtime.config.quietHoursStart, runtime.config.quietHoursEnd)
        if (quiet?.contains(LocalTime.now()) == true) return Result.success()
        runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("soko_audit_due", ""))
        return Result.success()
    }
}
class ConfigSyncWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        runtime.awaitReady().workLoop.wake(
            co.sanaa.agent.core.work.WakeReason.ExternalEvent("config_sync_due", ""),
        )
        return Result.success()
    }
}

object AgentWorkScheduler {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun scheduleAll(context: Context, @Suppress("UNUSED_PARAMETER") broadcastTime: String) {
        val work = WorkManager.getInstance(context)
        // Cancel legacy API-era and unapproved side-effecting jobs. Screen-first
        // work now runs only from an explicit owner schedule or a future
        // standing policy with an occurrence receipt.
        listOf("agent_conversations", "agent_follow_up", "agent_listings", "agent_morning").forEach(work::cancelUniqueWork)
        work.enqueueUniquePeriodicWork("agent_config", ExistingPeriodicWorkPolicy.UPDATE, periodic<ConfigSyncWorker>(12, TimeUnit.HOURS))
        work.enqueueUniquePeriodicWork("agent_health", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<HealthWorker>(30, TimeUnit.MINUTES).build())
        work.enqueueUniquePeriodicWork("amara_nightly_doctor", ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<NightlyDoctorWorker>(1, TimeUnit.HOURS).build())
        work.enqueueUniquePeriodicWork("amara_work_loop_pulse", ExistingPeriodicWorkPolicy.UPDATE, periodic<AmaraWorkPulseWorker>(15, TimeUnit.MINUTES))
        // Daily commercial cycle: morning plan / during-day recheck / end-of-day brief,
        // phased by the OWNER-configured timezone with per-day occurrence keys.
        work.enqueueUniquePeriodicWork("agent_commercial_cycle", ExistingPeriodicWorkPolicy.UPDATE, periodic<CommercialCycleWorker>(4, TimeUnit.HOURS))
        // Rebuild one-time wake requests after reboot or scheduler database recovery.
        runCatching {
            co.sanaa.agent.core.CommitmentStore(context).use { store ->
                store.upcoming(limit = 50).forEach { scheduleMeetingReminder(context, it) }
            }
        }
        if (co.sanaa.agent.core.AgentRuntime.get(context).config.proactiveReadOnlyAudits) {
            work.enqueueUniquePeriodicWork("amara_read_only_shop_audit", ExistingPeriodicWorkPolicy.UPDATE, periodic<ReadOnlyShopAuditWorker>(6, TimeUnit.HOURS))
        } else {
            work.cancelUniqueWork("amara_read_only_shop_audit")
        }
    }

    fun scheduleMorning(context: Context, time: String) {
        val request = OneTimeWorkRequestBuilder<MorningBroadcastWorker>().setConstraints(network)
            .setInitialDelay(delayUntil(time), TimeUnit.MILLISECONDS).addTag("morning_broadcast").build()
        WorkManager.getInstance(context).enqueueUniqueWork("agent_morning", ExistingWorkPolicy.REPLACE, request)
    }

    fun scheduleRecurring(context: Context, taskId: Long, nextRunAt: Long) {
        val request = OneTimeWorkRequestBuilder<ScheduledCommandWorker>()
            .setInputData(workDataOf(ScheduledCommandWorker.TASK_ID to taskId))
            .setInitialDelay(ScheduleCalculator.delayMillis(nextRunAt), TimeUnit.MILLISECONDS)
            .addTag("amara_recurring")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork("amara_recurring_$taskId", ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelRecurring(context: Context, taskId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork("amara_recurring_$taskId")
    }

    fun scheduleMeetingReminder(context: Context, commitment: co.sanaa.agent.core.Commitment) {
        val name = "amara_meeting_reminder_${commitment.id}"
        val manager = WorkManager.getInstance(context)
        val dueAt = commitment.agreedAt - commitment.reminderLeadMinutes * 60_000L
        if (commitment.confirmationStatus != co.sanaa.agent.core.CommitmentStore.Confirmation.AGREED ||
            commitment.reminderRecipients != "customer" || dueAt <= 0 ||
            commitment.agreedAt <= System.currentTimeMillis()) {
            manager.cancelUniqueWork(name)
            return
        }
        val request = OneTimeWorkRequestBuilder<MeetingReminderWakeWorker>()
            .setInputData(workDataOf("commitment_id" to commitment.id))
            .setInitialDelay((dueAt - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .addTag("amara_meeting_reminder")
            .build()
        manager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    /** Schedule the next governed TikTok opportunity at the owner's selected cadence. */
    fun scheduleTikTokTest(context: Context) {
        val interval = co.sanaa.agent.core.SecureConfig(context).tikTokPostIntervalMinutes.coerceIn(10, 480)
        val work = OneTimeWorkRequestBuilder<co.sanaa.agent.workers.TikTokGrowthWorker>()
            .setInitialDelay(interval, TimeUnit.MINUTES)
            .addTag(co.sanaa.agent.workers.TikTokGrowthWorker.TAG)
            .setInputData(workDataOf("batch_id" to System.currentTimeMillis().toString()))
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(co.sanaa.agent.workers.TikTokGrowthWorker.TAG, ExistingWorkPolicy.REPLACE, work)
    }

    private inline fun <reified T : ListenableWorker> periodic(interval: Long, unit: TimeUnit, initialDelayMs: Long = 0) =
        PeriodicWorkRequestBuilder<T>(interval, unit).setConstraints(network).setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS).build()

    private fun delayUntil(value: String): Long {
        val targetTime = runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(7, 0))
        val now = LocalDateTime.now(); var target = now.toLocalDate().atTime(targetTime)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return NativeBridge.nextScheduledDelay(System.currentTimeMillis(), System.currentTimeMillis() + Duration.between(now, target).toMillis())
    }
}

/** Administrative cleanup can outlive a broadcast and survives process restart. */
class OwnerBacklogCleanupWorker(context: Context, params: WorkerParameters) : AgentWorker(context, params) {
    override suspend fun doWork(): Result {
        // Old durable jobs did not retain the owner's acknowledgment. Do not
        // turn a legacy retry into new retirement/restart authorization.
        if (!inputData.getBoolean("explicit_owner_retirement_v1", false))
            return Result.failure(androidx.work.workDataOf("reason" to "owner_acknowledgment_required"))
        if(co.sanaa.agent.core.UiStartupWindow.active()) return Result.retry()
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        val prefs=applicationContext.getSharedPreferences("owner_backlog_archive",Context.MODE_PRIVATE)
        try {
            val now=System.currentTimeMillis()
            val cutoff=inputData.getLong("cutoff_at",now).coerceIn(1L,now)
            if(!inputData.getBoolean("whatsapp_only",false) && inputData.getBoolean("enable_nightly",false)) {
                val zone=java.time.ZoneId.of(inputData.getString("owner_timezone") ?: "Africa/Kampala")
                check(applicationContext.getSharedPreferences("nightly_doctor",Context.MODE_PRIVATE).edit()
                    .putString("owner_timezone",zone.id).putBoolean("all_channel_backlog_cleanup",true)
                    .putBoolean("customer_backlog_cleanup",true).commit())
                runtime.config.nightlyDoctorEnabled=true
            }
            val whatsappOnly=inputData.getBoolean("whatsapp_only",false)
            co.sanaa.agent.core.work.OwnerBacklogCleanup(applicationContext).run(runtime,cutoff,now,whatsAppOnly=whatsappOnly)
            var reclaimed=0L
            // Small independent batches release database locks between passes.
            // Ordinary health maintenance continues trimming after this catch-up.
            for(batch in 0 until if(whatsappOnly) 0 else 8) {
                kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.let { if(!it.isActive) throw kotlinx.coroutines.CancellationException("Maintenance cancelled") }
                val bytes=runtime.queue.withExclusiveDeviceAction {
                    if(!runtime.workLoop.idleForQuietMaintenance()) throw co.sanaa.agent.core.work.MaintenanceDeferred("waiting_for_current_work")
                    val result=co.sanaa.agent.actions.BoundMediaCleanupPolicy(applicationContext.filesDir,runtime.memory,runtime.workQueue).reclaimOldVerified()
                    (result["reclaimedBytes"] as? Number)?.toLong() ?: 0L
                }
                reclaimed+=bytes
                if(bytes==0L) break
                kotlinx.coroutines.delay(100)
            }
            check(prefs.edit().putLong("last_worker_completed_at",System.currentTimeMillis()).putLong("worker_reclaimed_bytes",reclaimed)
                .remove("last_worker_error").commit())
            runtime.workLoop.wake(co.sanaa.agent.core.work.WakeReason.ExternalEvent("owner_backlog_retired",""))
            return Result.success()
        } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(deferred:co.sanaa.agent.core.work.MaintenanceDeferred) {
            prefs.edit().putString("last_worker_error",deferred.reason).commit()
            return Result.retry()
        } catch(error:Exception) {
            prefs.edit().putString("last_worker_error",error.javaClass.simpleName).commit()
            return if(runAttemptCount<3) Result.retry() else Result.failure()
        }
    }
}
