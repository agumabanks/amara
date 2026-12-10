package co.sanaa.agent.actions

/** WhatsApp self/status surfaces can occur in legacy imports, but are never group destinations. */
internal object WhatsAppReservedGroupTarget {
    fun matches(name: String): Boolean = name.trim().lowercase() in
        setOf("you", "you (you)", "message yourself", "my status", "my statuses")
}
