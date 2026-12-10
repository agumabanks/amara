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
  val pin=if(staffLogin)AgentRuntime.get(context).sokoPin() else ""
  val home=actions.recoverSokoHome(pin)
  if(home && staffLogin)AgentRuntime.get(context).sokoCredentialGate.recordLoginAccepted()
  val signedShopVerified = !staffLogin && runCatching { TerminalShopIdentity.readFresh(context);true }.getOrDefault(false)
  EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("staff_lock_observed",staffLogin).put("home_verified",home)
    .put("signed_shop_verified",signedShopVerified).put("publication_attempted",false))
  return TerminalSessionRecoveryPolicy.ready(home,staffLogin,signedShopVerified)
 }
}
