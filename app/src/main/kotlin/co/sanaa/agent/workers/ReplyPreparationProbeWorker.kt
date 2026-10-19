package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.core.AgentRuntime
import org.json.JSONObject

/** Read-only synthetic preparation. Never opens WhatsApp or dispatches a message. */
class ReplyPreparationProbeWorker(context: Context, parameters: WorkerParameters): CoroutineWorker(context,parameters) {
    override suspend fun doWork(): Result {
        val started=System.currentTimeMillis()
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        val result=try {
            runtime.humanConversation.demonstrateReplyPreparation().put("completed",true)
        } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(error:Exception) {
            JSONObject().put("synthetic",true).put("completed",false)
                .put("failure_kind",(error as? co.sanaa.agent.api.ModelResponseException)?.kind?.name ?: error.javaClass.simpleName)
                .put("send_attempted",false).put("delivery_verified",false)
        }
        result.put("started_at",started).put("finished_at",System.currentTimeMillis())
        java.io.File(applicationContext.filesDir,"reply-preparation-probe.json").writeText(result.toString())
        runtime.evaluation.record("synthetic_reply_preparation",fields=result)
        return Result.success()
    }
}

/** Explicit saved-session read, serialized against phone actions, with no send path. */
class TerminalSessionReadWorker(context: Context, parameters: WorkerParameters): CoroutineWorker(context,parameters) {
    override suspend fun doWork(): Result {
        val runtime=AgentRuntime.get(applicationContext).awaitReady()
        val expected=co.sanaa.agent.core.TerminalShopIdentity.observedScopeHint(applicationContext)
        val result=try {
            runtime.queue.withExclusiveDeviceAction {
                val recovered=co.sanaa.agent.core.TerminalSessionScreenRecovery.reopen(applicationContext,runtime.actions)
                val identity=if(recovered) co.sanaa.agent.core.TerminalShopIdentity.readFresh(applicationContext) else null
                JSONObject().put("recovered",recovered).put("signed_shop_verified",identity!=null)
                    .put("shop_scope",identity?.scope.orEmpty()).put("same_shop",identity!=null && identity.scope==expected)
            }
        } catch(cancelled:kotlinx.coroutines.CancellationException) { throw cancelled }
        catch(error:Exception) {JSONObject().put("recovered",false).put("failure_kind",error.javaClass.simpleName)}
        result.put("at",System.currentTimeMillis()).put("send_attempted",false)
        java.io.File(applicationContext.filesDir,"terminal-session-read.json").writeText(result.toString())
        runtime.evaluation.record("controlled_terminal_session_read",fields=result)
        return Result.success()
    }
}
