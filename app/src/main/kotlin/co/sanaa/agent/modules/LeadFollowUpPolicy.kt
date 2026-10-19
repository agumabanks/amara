package co.sanaa.agent.modules

object LeadFollowUpPolicy {
    private val stoppedStages=setOf("DECLINED","OPTED_OUT","CLOSED","CONFIRMED","DORMANT")
    private val decline=Regex("(?i)^\\s*(?:please\\s+)?(?:i(?:'m| am)\\s+)?(?:not interested|no thanks|no thank you|stop messaging|do not contact|don't contact|unsubscribe|leave me alone)\\b")
    fun ownerOrNewMessage(lastVisible:String,outgoing:Boolean?,amaraReply:String):Boolean =
        outgoing!=true || lastVisible.isBlank() || amaraReply.isBlank() ||
            co.sanaa.agent.core.ContentHashing.normalize(lastVisible)!=co.sanaa.agent.core.ContentHashing.normalize(amaraReply)
    fun stopped(stage: String, recentIncoming: List<String>): Boolean =
        stage.uppercase() in stoppedStages || recentIncoming.any { decline.containsMatchIn(it) }
}
