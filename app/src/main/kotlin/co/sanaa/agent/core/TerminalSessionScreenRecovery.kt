package co.sanaa.agent.core
import android.content.Context
import co.sanaa.agent.actions.AccessibilityActions
import co.sanaa.agent.actions.TerminalRecoveryObservation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
/** Used only within an admitted, exclusive screen job. Never requests an OTP. */
internal object TerminalSessionScreenRecovery {
 suspend fun reopen(context:Context,actions:AccessibilityActions):Boolean {
  currentCoroutineContext().ensureActive()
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
  currentCoroutineContext().ensureActive()
  co.sanaa.agent.services.AccessibilityAgentService.instance?.refreshScreenObservation()
  // A signed assertion can outlive a logout. A blocked screen before or
  // after the provider read wins over an earlier successful home observation.
  fun observedClass() = actions.snapshot().let {
   TerminalRecoveryObservation.classify(it.packageName,it.visibleText)
  }
  val beforeProof=observedClass()
  val blocked=TerminalRecoveryObservation.blocksSessionReady(beforeProof)
  val signedShopVerified = !blocked && try {
   TerminalShopIdentity.readFresh(context)
   true
  } catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { false }
  currentCoroutineContext().ensureActive()
  val screenClass=if (blocked) beforeProof else observedClass()
  val staffLockRemaining=screenClass=="staff_lock"
  val ready=TerminalSessionRecoveryPolicy.ready(home,staffLockRemaining,signedShopVerified) &&
      !TerminalRecoveryObservation.blocksSessionReady(screenClass)
  if(ready && home && staffUnlockAttempted)AgentRuntime.get(context).sokoCredentialGate.recordLoginAccepted()
  EvaluationJournal(context).record("terminal_session_screen_recovery",fields=org.json.JSONObject()
    .put("staff_lock_observed",staffLogin).put("staff_unlock_attempted",staffUnlockAttempted).put("staff_lock_remaining",staffLockRemaining).put("home_verified",home)
    .put("launch_accepted",true).put("foreground_verified",true)
    .put("screen_class",screenClass)
    .put("failure_stage",when { ready -> "NONE"; screenClass=="workspace_load_retry_available" -> "WORKSPACE_RETRY_NOT_RECOVERED"; screenClass=="unclassified_retry" -> "UNCLASSIFIED_RETRY_SURFACE"; screenClass=="account_authentication" -> "ACCOUNT_AUTHENTICATION_REQUIRED"; staffLockRemaining -> "STAFF_UNLOCK_NOT_VERIFIED"; else -> "HOME_OR_SHOP_NOT_VERIFIED" })
    .put("signed_shop_verified",signedShopVerified).put("publication_attempted",false))
  return ready
 }
}
