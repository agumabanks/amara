package co.sanaa.agent.actions

/** Sanitized allowlisted labels only; never retain account/customer text or PINs. */
internal object TerminalRecoveryObservation {
    fun blocksSessionReady(screenClass:String):Boolean=screenClass in setOf(
        "foreign_app","account_authentication","staff_lock","workspace_load_retry_available","unclassified_retry")
    // Match the same account prompt as foreground home recovery, including
    // punctuation and line wrapping introduced by the accessibility provider.
    fun accountPrompt(labels: List<String>): Boolean {
        val text = labels.joinToString("").lowercase().filter(Char::isLetterOrDigit)
        return "enteryourphonenumber" in text || "verificationcode" in text ||
            ("wellcheckifyoualreadyhaveanaccount" in text && "continue" in text)
    }

    fun staffLock(labels: List<String>): Boolean =
        labels.any { "stafflogin" in it.lowercase().filter(Char::isLetterOrDigit) }

    fun classify(packageName:String,labels:List<String>):String = when {
        packageName!="com.soko24.soko_seller_terminal" -> "foreign_app"
        accountPrompt(labels) -> "account_authentication"
        staffLock(labels) -> "staff_lock"
        TerminalWorkspaceRetry.eligible(packageName,labels,false) -> "workspace_load_retry_available"
        labels.any { it.trim().equals("Retry",true) || it.trim().equals("Try again",true) } -> "unclassified_retry"
        labels.any { it.contains("Point of Sale",true) } -> "point_of_sale"
        labels.any { it.equals("SELLER TERMINAL",true) || it.equals("Soko24",true) } -> "loading_or_branding"
        else -> "unclassified"
    }
}
