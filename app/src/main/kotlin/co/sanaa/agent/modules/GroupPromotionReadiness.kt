package co.sanaa.agent.modules

/** Owner-facing readiness uses the same exact-directory decision as dispatch. No setting is changed. */
object GroupPromotionReadiness {
    fun describe(row:Map<String,Any>,matches:Int,exactBinding:Boolean):Map<String,Any> {
        val ready=row["promotionsReady"]==true && matches==1 && exactBinding
        val state=when {
            row["promote"]!=true -> "OFF"
            !ready -> "DESTINATION_REVIEW"
            row["paused"]==true && row["lastDispatchState"] in setOf("ACTING","VERIFICATION_PENDING","UNCERTAIN") -> "DELIVERY_REVIEW"
            row["paused"]==true -> "HELD"
            else -> "SCHEDULED"
        }
        return mapOf("promotionsReady" to ready,"directoryMatchCount" to matches,"promotionState" to state)
    }
}
