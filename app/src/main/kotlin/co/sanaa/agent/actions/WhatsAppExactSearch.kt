package co.sanaa.agent.actions

/** A shorter query is only a locator; selection must still prove the full target. */
internal object WhatsAppExactSearch {
    suspend fun open(queries: List<String>, foreground: () -> Boolean,
        enter: suspend (String) -> Boolean, exact: suspend (String) -> Boolean,
        settle: suspend () -> Unit): Boolean {
        for(query in queries.filter(String::isNotBlank).distinct().take(2)) {
            if(!foreground() || !enter(query)) return false
            repeat(20) {
                if(!foreground())return false
                if(exact(query))return true
                settle()
            }
        }
        return false
    }
}
