package co.sanaa.agent.core.business

import android.content.Context
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.ContentHashing
import co.sanaa.agent.core.SecureConfig
import org.json.JSONObject

/** Owner-requested drafts. No background generation and no live phone/account mutation. */
internal class BusinessMarketingService(private val context:Context,
    private val codec:co.sanaa.agent.core.SecretCodec=co.sanaa.agent.core.AndroidKeystoreCodec(),
    private val config:SecureConfig=SecureConfig(context),
    private val clock:()->Long={ System.currentTimeMillis() }) {
    private val profiles=BusinessProfileStore(context,codec)
    private val consent=BusinessDraftConsent(context)
    class Preparation(val scope:BusinessDraftConsent.Scope,val generation:Int)
    fun prepare(id:String,revision:Int):Preparation {
        val knowledge=profiles.draftKnowledge(id,revision)
        check(knowledge.optString("status")=="REVIEWED_FOR_DRAFTS_ONLY") { "REVIEWED_FACTS_REQUIRED" }
        return Preparation(BusinessDraftConsent.Scope(id,revision,ContentHashing.hash(knowledge.toString()),config.groqEndpoint,config.groqModel),consent.generation(id))
    }
    fun status(id:String,revision:Int):JSONObject=runCatching {
        val prepared=prepare(id,revision)
        JSONObject().put("status","PUBLIC_MARKETING_DRAFTS_ONLY").put("consentEnabled",consent.permits(prepared.scope))
            .put("generation",prepared.generation).put("processor","api.groq.com").put("model",prepared.scope.model)
            .put("external_actions_authorized",false)
    }.getOrElse { JSONObject().put("status","UNAVAILABLE").put("consentEnabled",false)
        .put("reason","Save and review current public facts. Only the configured official Groq endpoint is supported.") }
    fun grant(prepared:Preparation,days:Int):JSONObject {
        val current=prepare(prepared.scope.businessId,prepared.scope.profileRevision)
        check(current.scope==prepared.scope && current.generation==prepared.generation) { "CONSENT_CONTEXT_CHANGED" }
        consent.grant(current.scope,current.generation,days)
        return status(current.scope.businessId,current.scope.profileRevision)
    }
    fun revoke(id:String) { consent.revoke(id) }
    fun recent(id:String,revision:Int):JSONObject {
        val profile=profiles.read(id) ?: error("PROFILE_MISSING")
        check(profile.getInt("revision")==revision) { "PROFILE_CHANGED_RELOAD" }
        val knowledge=profiles.draftKnowledge(id,revision,clock())
        val currentHash=if(knowledge.optString("status")=="REVIEWED_FOR_DRAFTS_ONLY")ContentHashing.hash(knowledge.toString()) else null
        val archive=BusinessFactArchive(context,codec,"business-marketing-draft")
        val rows=archive.recent(id).map { reference ->
            val draft=archive.read(id,reference)
            check(draft.getString("status")=="UNREVIEWED_DRAFT" && !draft.getBoolean("external_actions_authorized")) { "DRAFT_ARCHIVE_INVALID" }
            draft.put("artifact_revision",reference.id).put("current_facts",currentHash!=null && draft.getInt("profile_revision")==revision && draft.getString("facts_hash")==currentHash)
        }
        return JSONObject().put("drafts",org.json.JSONArray(rows))
    }
    suspend fun generate(request:BusinessMarketingContract.Request):JSONObject {
        val requestKey=java.util.UUID.randomUUID().toString()
        val practice=BusinessDraftPractice(context)
        val observed=practice.begin(request.businessId,request.profileRevision,requestKey)
        fun current():BusinessMarketingContract.Context {
            val prepared=prepare(request.businessId,request.profileRevision)
            return BusinessMarketingContract.Context(request,profiles.draftKnowledge(request.businessId,request.profileRevision),prepared.scope,prepared.generation)
        }
        fun allowed(c:BusinessMarketingContract.Context,endpoint:String,model:String)=config.ownerAllowsWork() &&
            endpoint==c.consent.endpoint && model==c.consent.model && consent.permits(c.consent,c.consentGeneration)
        return try { BusinessMarketingWorkflow(::current,::allowed,
            model={ prompt,schema,permit ->
                practice.event(observed,"ATTEMPTED","MODEL_ATTEMPT")
                AmaraMemory(context).use { memory ->
                    GroqClient(config,memory).completeJson(prompt,schema,"business-draft:$requestKey",
                        includePrivateDeviceContext=false,publicBusinessDraft=true,requestPermit=permit)
                }
            },retain={ draft ->
                val c=current();check(allowed(c,c.consent.endpoint,c.consent.model)) { "MODEL_CONSENT_REVOKED" }
                check(draft.getString("facts_hash")==c.factHash) { "FACTS_CHANGED" }
                BusinessFactArchive(context,co.sanaa.agent.core.AndroidKeystoreCodec(),"business-marketing-draft")
                    .append(request.businessId,draft,null,System.currentTimeMillis()).id.also {
                        practice.event(observed,"ADMITTED","DRAFT_STORED",artifact=it)
                    }
            }).generate().also {
                practice.event(observed,"ADMITTED","UNREVIEWED_DRAFT_READY",artifact=it.getLong("artifact_revision"))
                it.put("practice_diagnostics",practice.recordingState(request.businessId,request.profileRevision))
            }
        } catch(cancelled:kotlinx.coroutines.CancellationException) {
            practice.event(observed,"UNCERTAIN","REQUEST_CANCELLED","REQUEST_CANCELLED");throw cancelled
        } catch(error:Exception) {
            val reason=BusinessDraftPractice.reason(error)
            practice.event(observed,if(reason=="DRAFT_UNAVAILABLE")"FAILED" else "BLOCKED","DRAFT_NOT_RETURNED",reason)
            throw error
        }
    }
}
