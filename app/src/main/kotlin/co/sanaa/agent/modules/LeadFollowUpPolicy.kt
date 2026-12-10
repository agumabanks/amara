package co.sanaa.agent.modules

object LeadFollowUpPolicy {
    private val stoppedStages=setOf("DECLINED","OPTED_OUT","CLOSED","CONFIRMED","DORMANT")
    private val decline=Regex("(?i)^\\s*(?:please\\s+)?(?:i(?:'m| am)\\s+)?(?:not interested|no thanks|no thank you|stop messaging|do not contact|don't contact|unsubscribe|leave me alone)\\b")
    fun stopped(stage: String, recentIncoming: List<String>): Boolean =
        stage.uppercase() in stoppedStages || recentIncoming.any { decline.containsMatchIn(it) }
}
