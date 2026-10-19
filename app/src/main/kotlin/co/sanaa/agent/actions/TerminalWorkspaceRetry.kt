package co.sanaa.agent.actions

/** Only the read-only workspace-load error, never payment, credentials or OTP. */
internal object TerminalWorkspaceRetry {
    fun eligible(packageName: String, labels: List<String>, alreadyRetried: Boolean): Boolean {
        if (alreadyRetried || packageName != "com.soko24.soko_seller_terminal") return false
        val text = labels.joinToString("\n").lowercase()
        if (labels.none { it.trim().equals("Try again", true) }) return false
        if (listOf("otp", "verification code", "phone number", "payment", "transaction", "confirm sale").any(text::contains)) return false
        return text.contains("workspace") && listOf("failed", "unable", "couldn't", "could not", "error", "cannot", "can’t").any(text::contains)
    }
}
