package co.sanaa.agent.core.business

import co.sanaa.agent.api.FieldType
import co.sanaa.agent.api.ModelSchema
import org.json.JSONObject

/** No phone action or automatic send path exists here. Model output always requires human review. */
internal class BusinessMarketingWorkflow(
    private val context:()->BusinessMarketingContract.Context,
    private val permitted:(BusinessMarketingContract.Context,String,String)->Boolean,
    private val model:suspend (String,ModelSchema,(String,String)->Boolean)->JSONObject,
    private val retain:(JSONObject)->Long,
    private val clock:()->Long=System::currentTimeMillis,
) {
    suspend fun generate():JSONObject {
        val initial=context();BusinessMarketingContract.validate(initial,clock())
        fun current(endpoint:String,model:String):Boolean=runCatching {
            val latest=context()
            BusinessMarketingContract.validate(latest,clock())
            latest.request==initial.request && latest.factHash==initial.factHash && latest.consent==initial.consent &&
                latest.consentGeneration==initial.consentGeneration && permitted(latest,endpoint,model)
        }.getOrDefault(false)
        check(current(initial.consent.endpoint,initial.consent.model)) { "MODEL_CONSENT_REQUIRED" }
        val generated=model(BusinessMarketingContract.prompt(initial,clock()),schema,::current)
        check(current(initial.consent.endpoint,initial.consent.model)) { "STALE_OR_REVOKED_MODEL_RESULT" }
        val draft=BusinessMarketingContract.validateResult(initial,generated,clock())
        val id=retain(draft)
        check(id>0) { "DRAFT_SAVE_UNCONFIRMED" }
        check(current(initial.consent.endpoint,initial.consent.model)) { "STALE_OR_REVOKED_MODEL_RESULT" }
        // A returned draft is still not posting authority and must be revalidated by any future publisher.
        return JSONObject(draft.toString()).put("artifact_revision",id)
    }
    companion object {
        val schema=ModelSchema("public_business_marketing_draft_v1",mapOf(
            "title" to FieldType.STRING,"body" to FieldType.STRING,
            "source_fields" to FieldType.ARRAY,"uncertainties" to FieldType.ARRAY),
            requiredNonBlank=setOf("title","body"),maxStringLengths=mapOf("title" to 100,"body" to 2000))
    }
}
