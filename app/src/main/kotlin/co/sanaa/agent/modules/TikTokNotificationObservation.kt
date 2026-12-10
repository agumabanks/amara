package co.sanaa.agent.modules

import co.sanaa.agent.core.work.*

/** An inbox review/skip/missing record must never masquerade as reply delivery. */
internal object TikTokNotificationObservation {
    fun status(state:String?):WorkStatus=when(state) {
        "VERIFIED" -> WorkStatus.DONE
        "SKIPPED",null -> WorkStatus.SKIPPED
        "NEEDS_REVIEW" -> WorkStatus.ESCALATED
        "UNCERTAIN","RESERVED" -> WorkStatus.PARTIAL
        else -> WorkStatus.FAILED
    }
    fun failure(state:String?,reason:String=""):FailureInfo?=when(state) {
        "VERIFIED","SKIPPED" -> null
        "NEEDS_REVIEW" -> FailureInfo(FailureClass.PRECONDITION_GONE,reason.ifBlank { "Own-ad comment needs review; no delivery proven" },false)
        "UNCERTAIN","RESERVED" -> FailureInfo(FailureClass.UNKNOWN,"Own-ad reply may have been dispatched; review its receipt without repeating it",false)
        "FAILED" -> FailureInfo(FailureClass.UNKNOWN,"Own-ad comment reply failed; reservation retained, no automatic replay",false)
        null -> FailureInfo(FailureClass.PRECONDITION_GONE,"Own-ad comment record no longer available; no delivery proven",false)
        else -> FailureInfo(FailureClass.APP_STATE,"Own-ad review has no terminal inbox outcome; no delivery proven",false)
    }
}

internal object TikTokNotificationBinding {
    fun matches(recordedShop:String,recordedAccount:String,currentShop:String,currentAccount:String):Boolean =
        recordedShop.isNotBlank() && recordedShop==currentShop &&
            recordedAccount.matches(Regex("@[A-Za-z0-9._]{2,40}")) && recordedAccount.equals(currentAccount,true)
}
