package co.sanaa.agent.actions

/** Process-local navigation proof, never a recipient or send authorization. */
internal data class WhatsAppOriginSession(
    val identity: String, val label: String, val incoming: String, val windowId: Int, val openedAt: Long,
) {
    fun matches(identity: String, label: String, incoming: String, windowId: Int, now: Long): Boolean =
        this.identity.isNotBlank() && this.label.isNotBlank() && this.incoming.isNotBlank() &&
            this.identity == identity && this.label == label && this.incoming == incoming &&
            this.windowId == windowId && windowId >= 0 && now - openedAt in 0..120_000L
}
