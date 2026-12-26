package co.sanaa.agent.core.knowledge

import android.content.Context
import co.sanaa.agent.api.GroqClient
import co.sanaa.agent.core.*
import co.sanaa.agent.core.business.BusinessFactArchive
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Called for generation only inside the native one-use owner authorization callback. */
internal class LearningInvestigationService(private val context:Context,private val config:SecureConfig=SecureConfig(context),
    private val identity:()->TerminalShopIdentity={ TerminalShopIdentity.readFresh(context) },
    private val clock:()->Long=System::currentTimeMillis,private val elapsed:()->Long=android.os.SystemClock::elapsedRealtime) {
    class Preparation(val context:LearningInvestigationContract.Context,val name:String,val consent:LearningObservationConsent.Snapshot) {
        val used=AtomicBoolean(false)
    }
    private val consent=LearningObservationConsent(context)
    fun prepare():Preparation {
        check(config.ownerAllowsWork()) { "OWNER_PAUSED" }
        val business=LearningReviewService(context,identity,clock).prepare()
        val accepted=consent.snapshot(business.scope,clock()) ?: error("OBSERVATION_CONSENT_REQUIRED")
        val snapshot=LearningOutcomeReview(context).read(business.scope,clock(),true,10,true)
        val c=LearningInvestigationContract.Context(business.scope,accepted.generation,config.groqEndpoint,config.groqModel,snapshot.toString())
        LearningInvestigationContract.validate(c)
        check(GroqClient(config).configuredKeyCount()>0) { "MODEL_CONFIGURATION_REQUIRED" }
        return Preparation(c,business.name,accepted)
    }
    suspend fun generate(prepared:Preparation):JSONObject {
        check(prepared.used.compareAndSet(false,true)) { "INVESTIGATION_AUTHORIZATION_USED" }
        val start=elapsed();val until=Math.addExact(start,120000)
        val c=prepared.context
        fun permitted(endpoint:String,model:String):Boolean=runCatching {
            val signed=LearningReviewService(context,identity,clock).prepare()
            signed.scope==c.scope && signed.generation==c.generation && consent.snapshot(c.scope,clock())==prepared.consent &&
                config.ownerAllowsWork() && config.groqEndpoint==c.endpoint && config.groqModel==c.model && endpoint==c.endpoint && model==c.model &&
                elapsed() in start until until
        }.getOrDefault(false)
        return LearningInvestigationWorkflow(c,::permitted,model={ prompt,schema,permit ->
            AmaraMemory(context).use { memory -> GroqClient(config,memory).completeJson(prompt,schema,"learning-investigation:${java.util.UUID.randomUUID()}",
                includePrivateDeviceContext=false,localEvidenceReview=true,requestPermit=permit) }
        },retain={ draft ->
            check(permitted(c.endpoint,c.model)) { "INVESTIGATION_CONTEXT_CHANGED" }
            draft.put("created_at",clock()).put("review_until",minOf(prepared.consent.until,Math.addExact(clock(),7*86_400_000L)))
            BusinessFactArchive(context,AndroidKeystoreCodec(),"learning-investigation").append(ContentHashing.hash(c.scope),draft,null,clock()).id
        }).generate()
    }
    fun recent():JSONObject {
        val business=LearningReviewService(context,identity,clock).prepare()
        val id=ContentHashing.hash(business.scope)
        val archive=BusinessFactArchive(context,AndroidKeystoreCodec(),"learning-investigation")
        val rows=archive.recent(id).map { ref ->
            val draft=archive.read(id,ref)
            check(draft.getString("status")=="UNREVIEWED_INVESTIGATION" && !draft.getBoolean("automatic_changes") && !draft.getBoolean("cause_verified"))
            draft.put("artifact_revision",ref.id).put("current_context",consent.snapshot(business.scope,clock())?.generation==draft.getInt("consent_generation") && draft.getLong("review_until")>clock())
        }
        return JSONObject().put("proposals",JSONArray(rows)).put("automatic_changes",false)
    }
}
