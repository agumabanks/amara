package co.sanaa.agent.core.work

/** Read-only recovery of a transiently empty profile, never of a changed account. */
object DailyPostingIdentity {
    suspend fun blocker(expectedAccount: String, expectedShop: String, actualShop: String,
        observeHandle: suspend () -> String?, settle: suspend () -> Unit,
        platform: String = "TikTok"): String? {
        require(platform in setOf("TikTok", "YouTube"))
        if(expectedShop.isBlank() || expectedShop!=actualShop)
            return "$platform account or shop does not match today's plan; no post dispatched"
        if(!expectedAccount.matches(Regex("@[A-Za-z0-9._-]{2,100}")))
            return "Daily plan account binding is invalid; no post dispatched"
        repeat(2) { attempt ->
            val observed=observeHandle()?.takeIf { it.isNotBlank() }
            if(observed!=null) return if(observed.equals(expectedAccount,true)) null
                else "$platform account or shop does not match today's plan; no post dispatched"
            if(attempt==0) settle()
        }
        return "$platform own-${if(platform == "TikTok") "profile" else "channel"} identity remained unreadable after bounded recovery; no post dispatched"
    }
}
