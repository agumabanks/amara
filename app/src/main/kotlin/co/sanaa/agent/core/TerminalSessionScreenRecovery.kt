package co.sanaa.agent.core
import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
/** Used only within an admitted, exclusive screen job. Never requests an OTP. */
internal object TerminalSessionScreenRecovery {
 suspend fun reopen(context:Context,actions:AccessibilityActions):Boolean {
  val launched=actions.openSokoTerminal()
  if(!launched || actions.waitForForegroundPackage(SokoTerminalBridge.PACKAGE,45_000)==null) {
   EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("launch_accepted",launched).put("foreground_verified",false).put("home_verified",false).put("publication_attempted",false))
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
  EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("staff_lock_observed",staffLogin).put("staff_unlock_attempted",staffUnlockAttempted).put("staff_lock_remaining",staffLockRemaining).put("home_verified",home)
    .put("signed_shop_verified",signedShopVerified).put("publication_attempted",false))
  return TerminalSessionRecoveryPolicy.ready(home,staffLockRemaining,signedShopVerified)
 }
}
