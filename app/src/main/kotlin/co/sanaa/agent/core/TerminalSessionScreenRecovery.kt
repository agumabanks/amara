package co.sanaa.agent.core
import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
/** Used only within an admitted, exclusive screen job. Never requests an OTP. */
internal object TerminalSessionScreenRecovery {
 suspend fun reopen(context:Context,actions:AccessibilityActions):Boolean {
  val launched=actions.openSokoTerminal()
  if(!launched || actions.waitForForegroundPackage(SokoTerminalBridge.PACKAGE,45_000)==null) {
   EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("launch_accepted",launched).put("foreground_verified",false).put("home_verified",false)
    .put("failure_stage",if(launched) "FOREGROUND_NOT_VERIFIED" else "LAUNCH_NOT_ACCEPTED").put("publication_attempted",false))
   return false
  }
  co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
  val staffLogin=actions.snapshot().contains("Staff Login")
  var staffUnlockAttempted=false
  val home=actions.recoverSokoHome {
   staffUnlockAttempted=true
   AgentRuntime.get(context).sokoPin()
  }
  if(home && staffUnlockAttempted)AgentRuntime.get(context).sokoCredentialGate.recordLoginAccepted()
  co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
  val staffLockRemaining=actions.snapshot().contains("Staff Login")
  val signedShopVerified = !staffLockRemaining && runCatching { TerminalShopIdentity.readFresh(context);true }.getOrDefault(false)
  val finalScreen=actions.snapshot()
  val screenClass=co.sanaa.agent.actions.TerminalRecoveryObservation.classify(finalScreen.packageName,finalScreen.visibleText)
  val ready=TerminalSessionRecoveryPolicy.ready(home,staffLockRemaining,signedShopVerified) &&
      !co.sanaa.agent.actions.TerminalRecoveryObservation.blocksSessionReady(screenClass)
  EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("staff_lock_observed",staffLogin).put("staff_unlock_attempted",staffUnlockAttempted).put("staff_lock_remaining",staffLockRemaining).put("home_verified",home)
    .put("launch_accepted",true).put("foreground_verified",true)
    .put("screen_class",screenClass)
    .put("failure_stage",when { ready -> "NONE"; screenClass=="workspace_load_retry_available" -> "WORKSPACE_RETRY_NOT_RECOVERED"; screenClass=="unclassified_retry" -> "UNCLASSIFIED_RETRY_SURFACE"; screenClass=="account_authentication" -> "ACCOUNT_AUTHENTICATION_REQUIRED"; staffLockRemaining -> "STAFF_UNLOCK_NOT_VERIFIED"; else -> "HOME_OR_SHOP_NOT_VERIFIED" })
    .put("signed_shop_verified",signedShopVerified).put("publication_attempted",false))
  return ready
 }
}
