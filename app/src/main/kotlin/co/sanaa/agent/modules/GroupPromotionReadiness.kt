package co.sanaa.agent.modules

/** Owner-facing readiness uses the same exact-directory decision as dispatch. No setting is changed. */
object GroupPromotionReadiness {
    const val PRIOR_DISPATCH_REVIEW = "Prior group effect may have been dispatched; review or reconcile its receipt before retry"

    fun describe(row:Map<String,Any>,matches:Int,exactBinding:Boolean):Map<String,Any> {
        val ready=row["promotionsReady"]==true && matches==1 && exactBinding
        // A later schedule row can be VERIFIED or NOT_STARTED while an older
        // effect still holds this destination. Use the recorded recovery check,
        // without changing either receipt or permission.
        val deliveryReview=row["paused"]==true && (
            row["lastDispatchState"] in setOf("CLAIMED","ACTING","VERIFICATION_PENDING","UNCERTAIN") ||
            row["priorDeliveryHold"]==true || !row.containsKey("priorDeliveryHold") &&
                row["lastCheckPassed"]==false && row["lastCheck"]==PRIOR_DISPATCH_REVIEW)
        val state=when {
            row["promote"]!=true -> "OFF"
            !ready -> "DESTINATION_REVIEW"
            deliveryReview -> "DELIVERY_REVIEW"
            row["paused"]==true -> "HELD"
            else -> "SCHEDULED"
        }
        return mapOf("promotionsReady" to ready,"directoryMatchCount" to matches,"promotionState" to state,
            "deliveryReviewRequired" to deliveryReview)
    }
}
