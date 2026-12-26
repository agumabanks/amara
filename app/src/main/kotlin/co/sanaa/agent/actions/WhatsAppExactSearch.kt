package co.sanaa.agent.actions

/** A shorter query is only a locator; selection must still prove the full target. */
internal object WhatsAppExactSearch {
    suspend fun open(queries: List<String>, foreground: () -> Boolean,
        enter: suspend (String) -> Boolean, exact: suspend (String) -> Boolean,
        confirm: suspend () -> Boolean,
        settle: suspend () -> Unit): Boolean {
        for(query in queries.filter(String::isNotBlank).distinct().take(2)) {
            if(!foreground() || !enter(query)) return false
            repeat(20) {
                if(!foreground())return false
                val selected=exact(query)
                settle()
                if(!foreground())return false
                if (selected) {
                    // A tablet can still expose the old directory after a successful tap.
                    // Give the header its own bounded window, including on the final poll.
                    // Do not change the query or select another row mid-transition.
                    repeat(12) { check ->
                        if (check > 0) settle()
                        if (!foreground()) return false
                        if (confirm()) return true
                    }
                    return false
                }
            }
        }
        return false
    }
}
