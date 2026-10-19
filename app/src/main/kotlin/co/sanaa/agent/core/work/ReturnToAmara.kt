package co.sanaa.agent.core.work

/** Bounded app handoff, independent of whether the last business job succeeded.
 * It never touches another app's editor or repeats a publication trigger. */
internal object ReturnToAmara {
    enum class Outcome { RETURNED, OWNER_ACTIVE, UNAVAILABLE }
    suspend fun recover(ownerActive: () -> Boolean, currentPackage: () -> String,
        agentPackage: String, launch: () -> Boolean, refresh: () -> Unit,
        settle: suspend () -> Unit): Outcome {
        repeat(3) {
            if(ownerActive()) return Outcome.OWNER_ACTIVE
            refresh()
            if(currentPackage()==agentPackage) return Outcome.RETURNED
            if(!launch()) return Outcome.UNAVAILABLE
            repeat(6) {
                settle()
                if(ownerActive()) return Outcome.OWNER_ACTIVE
                refresh()
                if(currentPackage()==agentPackage) return Outcome.RETURNED
            }
        }
        return Outcome.UNAVAILABLE
    }
}
