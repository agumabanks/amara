package co.sanaa.agent.core.knowledge

import co.sanaa.agent.api.ModelSchema
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** One approved logical request permits at most one actual provider attempt. */
internal class LearningInvestigationWorkflow(private val context:LearningInvestigationContract.Context,
    private val permitted:(String,String)->Boolean,
    private val model:suspend (String,ModelSchema,(String,String)->Boolean)->JSONObject,
    private val retain:(JSONObject)->Long) {
    suspend fun generate():JSONObject {
        LearningInvestigationContract.validate(context)
        fun current(endpoint:String=context.endpoint,modelName:String=context.model)=endpoint==context.endpoint && modelName==context.model && permitted(endpoint,modelName)
        check(current()) { "INVESTIGATION_PERMISSION_UNAVAILABLE" }
        val sent=AtomicBoolean(false)
        val generated=model(LearningInvestigationContract.prompt(context),LearningInvestigationContract.schema) { endpoint,modelName ->
            current(endpoint,modelName) && sent.compareAndSet(false,true)
        }
        check(sent.get()) { "INVESTIGATION_ATTEMPT_UNCONFIRMED" }
        check(current()) { "INVESTIGATION_CONTEXT_CHANGED" }
        val draft=LearningInvestigationContract.result(context,generated)
        val id=retain(draft);check(id>0) { "INVESTIGATION_SAVE_UNCONFIRMED" }
        check(current()) { "INVESTIGATION_CONTEXT_CHANGED" }
        return JSONObject(draft.toString()).put("artifact_revision",id)
    }
}
