package co.sanaa.agent.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.sanaa.agent.core.AgentRuntime
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/** Explicit owner-started, one synthetic asset case. No UI or send primitives. */
class WhatsAppQualityWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val runtime = AgentRuntime.get(applicationContext).awaitReady()
        val id = inputData.getString("case_id").orEmpty()
        val corpus = JSONObject(applicationContext.assets.open("evaluation/whatsapp-quality-v1.json").bufferedReader().use { it.readText() })
        val cases = corpus.getJSONArray("cases")
        val fixture = (0 until cases.length()).map(cases::getJSONObject).singleOrNull { it.getString("id") == id }
            ?: return Result.failure()
        // A manual evaluation cannot compete with a ready sales reply or probe a
        // credential whose reset is already known. No unattended batch runner.
        if (!runtime.config.ownerAllowsWork() || runtime.workQueue.hasReadyIncomingReply() ||
            (runtime.groq.replyCredentialWaitMs() ?: 0L) > 0) return Result.retry()
        val started = System.currentTimeMillis()
        val result = try {
            runtime.humanConversation.evaluateReplyQuality(fixture).put("completed", true)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            JSONObject().put("case_id", id).put("synthetic", true).put("completed", false)
                .put("failure_kind", (error as? co.sanaa.agent.api.ModelResponseException)?.kind?.name ?: error.javaClass.simpleName)
                .put("send_attempted", false).put("delivery_verified", false)
        }
        result.put("started_at", started).put("finished_at", System.currentTimeMillis())
        java.io.File(applicationContext.filesDir, "reply-quality-$id.json").writeText(result.toString())
        try {
            applicationContext.getExternalFilesDir("evaluation")?.let { directory ->
                check(directory.isDirectory || directory.mkdirs())
                val file = android.util.AtomicFile(java.io.File(directory, "reply-quality-$id.json"))
                val output = file.startWrite()
                try { output.write(result.toString().toByteArray(Charsets.UTF_8)); file.finishWrite(output) }
                catch (error: Exception) { file.failWrite(output); throw error }
            }
        } catch (error: Exception) { result.put("export_failure_kind", error.javaClass.simpleName) }
        runtime.evaluation.record("reply_quality_evaluation", fields = result)
        return Result.success()
    }
}
