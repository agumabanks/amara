package co.sanaa.agent.core

/** Local display snapshot only; this hint never authorizes an outbound action. */
internal object ScopedManagerUpdates {
    data class Snapshot(val scopeHash: String, val updates: List<String>)

    fun read(scope: () -> String?, updates: (String) -> List<String>): Snapshot {
        val before = scope()
        check(before != null && before.matches(Regex("[1-9][0-9]*:[1-9][0-9]*"))) {
            "Business scope unavailable"
        }
        val rows = updates(before)
        check(scope() == before) { "Business scope changed during read" }
        return Snapshot(ContentHashing.hash(before), rows.distinct())
    }
}
