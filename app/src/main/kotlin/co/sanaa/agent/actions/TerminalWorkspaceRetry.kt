package co.sanaa.agent.actions

/** Only the read-only workspace-load error, never payment, credentials or OTP. */
internal object TerminalWorkspaceRetry {
    fun protectsSession(labels: List<String>): Boolean {
        if (TerminalRecoveryObservation.accountPrompt(labels) || TerminalRecoveryObservation.staffLock(labels)) return true
        val text = labels.joinToString("\n").lowercase()
        return listOf("otp", "verification code", "phone number", "payment", "transaction", "confirm sale", "password").any(text::contains)
    }

    fun eligible(packageName: String, labels: List<String>, alreadyRetried: Boolean): Boolean {
        if (alreadyRetried || packageName != "com.soko24.soko_seller_terminal") return false
        val text = labels.joinToString("\n").lowercase()
        if (labels.none { it.trim().equals("Try again", true) }) return false
        if (protectsSession(labels)) return false
        return text.contains("workspace") && listOf("failed", "unable", "couldn't", "could not", "error", "cannot", "can’t").any(text::contains)
    }
}
