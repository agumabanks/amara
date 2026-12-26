package co.sanaa.agent.api

import co.sanaa.agent.core.SecureConfig
import org.json.JSONArray
import org.json.JSONObject

/** Dedicated credentials never fall back to, or become available to, marketing. */
class WhatsAppAiRouting(private val config:SecureConfig) {
    private fun split(value:String)=value.split(Regex("[\\n,;]+")).map(String::trim).filter(String::isNotBlank).distinct().take(16)
    fun available():List<String> = split(listOf(config.groqApiKey,config.groqApiKey2,config.groqApiKeys).joinToString("\n"))
    fun mode()=config.whatsAppAiConfiguration().optString("mode","shared")
    fun isolated()=mode()!="shared"
    fun model()=config.whatsAppAiConfiguration().optString("model").ifBlank {config.groqModel}
    private fun reserved():Set<String> = config.whatsAppAiConfiguration().optJSONArray("reserved")?.let {a->(0 until a.length()).map(a::getString).toSet()}.orEmpty()
    private fun dedicated():List<String> = split(config.whatsAppAiConfiguration().optString("keys"))
    fun replyKeys():List<String> = when(mode()) {
        "reserved"->available().filter {ModelGateway.sha256Hex(it) in reserved()}
        "dedicated"->dedicated()
        else->available()
    }
    fun generalKeys():List<String> = if(!isolated())available() else available().filter {it !in replyKeys()}
    fun status():JSONObject=JSONObject().put("mode",mode()).put("model",model())
        .put("reserved",JSONArray(reserved().toList())).put("replyKeyCount",replyKeys().size)
        .put("generalKeyCount",generalKeys().size).put("dedicatedKeyStored",dedicated().isNotEmpty())
        .put("available",JSONArray(available().mapIndexed {i,key->JSONObject().put("id",ModelGateway.sha256Hex(key)).put("label","Configured key ${i+1}")}))
    fun save(mode:String,model:String,reservedIds:List<String>,newKeys:String?,clearKeys:Boolean=false):JSONObject {
        require(mode in setOf("shared","reserved","dedicated"))
        require(model.isBlank() || model.matches(Regex("[A-Za-z0-9._/-]{1,100}"))) {"Enter a valid Groq model ID"}
        val ids=reservedIds.distinct();require(ids.all {id->available().any {ModelGateway.sha256Hex(it)==id}}) {"A selected credential changed; reload settings"}
        val keys=if(clearKeys)emptyList() else newKeys?.takeIf(String::isNotBlank)?.let(::split) ?: dedicated()
        require(keys.all {it.length in 20..512 && it.matches(Regex("[A-Za-z0-9_-]+"))}) {"Enter valid Groq keys, one per line"}
        require(mode!="reserved" || ids.isNotEmpty()) {"Reserve at least one configured key"}
        require(mode!="dedicated" || keys.isNotEmpty()) {"Enter a dedicated WhatsApp key"}
        // The new lane retains any real 429 wait already observed for these keys.
        val generalWaits=config.groqCooldowns();val replyWaits=config.whatsAppGroqCooldowns()
        val known=(generalWaits.keys+replyWaits.keys).associateWith {maxOf(generalWaits[it] ?: 0L,replyWaits[it] ?: 0L)}
        config.retainWhatsAppGroqCooldowns(known)
        config.retainGroqCooldowns(known)
        config.retainWhatsAppAiConfiguration(JSONObject().put("mode",mode).put("model",model.trim())
            .put("reserved",JSONArray(ids)).put("keys",keys.joinToString("\n")))
        return status()
    }
}
