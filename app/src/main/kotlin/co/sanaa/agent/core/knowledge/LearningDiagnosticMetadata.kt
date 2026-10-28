package co.sanaa.agent.core.knowledge

import co.sanaa.agent.core.work.FailureClass
import co.sanaa.agent.core.work.WorkStatus
import org.json.JSONObject

/** Reported executor classification, never a verified root cause or permission to repair. */
internal object LearningDiagnosticMetadata {
    data class Input(val status:WorkStatus,val failure:FailureClass?,val attempt:Int)
    private val keys=setOf("schema","source","reported_status","reported_failure_class","attempt","consistent_report",
        "cause_verified","model_version","prompt_version","external_app_version")
    fun encode(input:Input?):JSONObject {
        if(input==null)return JSONObject()
        require(input.attempt in 0..10000) { "LEARNING_ATTEMPT_INVALID" }
        return JSONObject().put("schema",1).put("source","EXECUTOR_REPORTED")
            .put("reported_status",input.status.name).put("reported_failure_class",input.failure?.name ?: JSONObject.NULL)
            .put("attempt",input.attempt).put("consistent_report",input.status!=WorkStatus.DONE || input.failure==null)
            .put("cause_verified",false).put("model_version",JSONObject.NULL).put("prompt_version",JSONObject.NULL)
            .put("external_app_version",JSONObject.NULL)
    }
    fun decode(raw:String):JSONObject {
        require(raw.length<=2048) { "LEARNING_METADATA_UNAVAILABLE" }
        val value=JSONObject(raw)
        if(value.length()==0)return JSONObject().put("recorded",false).put("cause_verified",false)
        check(value.keys().asSequence().toSet()==keys && value.get("schema")==1 && value.getString("source")=="EXECUTOR_REPORTED")
        val status=WorkStatus.valueOf(value.getString("reported_status"))
        val failure=if(value.isNull("reported_failure_class"))null else FailureClass.valueOf(value.getString("reported_failure_class"))
        check(value.get("attempt") is Int && value.getInt("attempt") in 0..10000 &&
            value.get("consistent_report")== (status!=WorkStatus.DONE || failure==null) && value.get("cause_verified")==false)
        for(field in listOf("model_version","prompt_version","external_app_version"))check(value.isNull(field))
        return value.put("recorded",true)
    }
}
