package co.sanaa.agent.actions

/** Conservative account-health stops, not a captcha solver or a warning dismissor. */
internal object PostingAccountWarning {
    fun reason(labels: List<String>): String? {
        val exact=labels.map { it.trim().lowercase() }
        if(exact.any { it in setOf("captcha","security verification","verify you're not a robot","verify you are human") }) return "captcha_or_security_verification"
        if(exact.any { it.startsWith("account warning") || it.startsWith("your account has been suspended") || it.startsWith("your account is temporarily blocked") || it.startsWith("your account has been restricted") }) return "account_warning_or_block"
        if(exact.any { it.startsWith("too many attempts") || it.startsWith("you're posting too fast") || it.startsWith("you’re posting too fast") }) return "posting_rate_warning"
        return null
    }
}
