package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.core.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/** Explicit owner read inspection; cannot resume schedules or publish/reconcile. */
class WhatsAppGroupReadWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val runtime = AgentRuntime.get(applicationContext).awaitReady()
        val hash = inputData.getString("group_hash").orEmpty()
        val entry = runtime.contacts.listAll().singleOrNull { it.isGroup && ContentHashing.hash(it.id) == hash }
            ?: return Result.failure()
        val incomingReady=runtime.workQueue.hasReadyIncomingReply()
        val ownerOn=runtime.config.ownerAllowsWork()
        val ownerActive=DeviceActivityMonitor.isUserLikelyActive()
        if (incomingReady || !ownerOn || ownerActive) {
            runtime.evaluation.record("whatsapp_group_read_deferred",fields=JSONObject().put("group_id_hash",hash)
                .put("incoming_ready",incomingReady).put("owner_on",ownerOn).put("owner_active",ownerActive)
                .put("dispatch_attempted",false))
            return Result.retry()
        }
        val report = JSONObject().put("group_id_hash", hash).put("dispatch_attempted", false)
            .put("receipt_changed", false).put("permissions_changed", false).put("started_at", System.currentTimeMillis())
        runtime.workLoop.pauseForInspection(60_000)
        try {
            withTimeout(45_000) {
                runtime.queue.withExclusiveDeviceAction {
                    check(runtime.workQueue.activeClaimCount() == 0 && !runtime.workQueue.hasReadyIncomingReply())
                    val opened = runtime.actions.openWhatsAppGroup(entry.id, entry.displayName)
                    val read = if (opened) runtime.actions.verifyGroupReadable(entry.id, entry.displayName) else null
                    report.put("opened", opened)
                        .put("navigation_failure",Redactor.redact(runtime.actions.lastWhatsAppNavigationFailure).take(300))
                        .put("readable", read is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.Readable)
                        .put("admin_only", read is co.sanaa.agent.actions.WhatsAppNavigationOutcome.ReadVerification.ReadOnly)
                }
            }
        } catch (cancelled: CancellationException) {
            report.put("failure_kind", cancelled.javaClass.simpleName)
            throw cancelled
        } catch (error: Exception) { report.put("failure_kind", error.javaClass.simpleName) }
        finally {
            runtime.workLoop.pauseForInspection(0)
            report.put("finished_at", System.currentTimeMillis())
            runtime.evaluation.record("whatsapp_group_read_inspection", fields = report)
        }
        return Result.success()
    }
}
