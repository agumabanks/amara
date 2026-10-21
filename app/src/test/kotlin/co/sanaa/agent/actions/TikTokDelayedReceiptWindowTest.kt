package co.sanaa.agent.actions
import co.sanaa.agent.core.VerificationEvidence
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class TikTokDelayedReceiptWindowTest {
 @Test fun slowFirstGridScanDoesNotDiscardTheRemainingAuthorizedVerificationWindow() = runBlocking {
  var now=0L;var scans=0
  val result=awaitTikTokPublication(
   observe={VerificationEvidence(true,0.95,PublicationSurfaces.TIKTOK_PACKAGE,"published",1)},
   openLatest={scans++;if(scans==1){now=91_000;false}else true},
   foregroundAllowed={true},timeoutMs=180_000,pollMs=1,monotonicNow={now})
  assertTrue(result.verified);assertEquals(2,scans)
 }
 @Test fun repeatingProgressCannotExtendTheHardLimitOrClaimAnUnobservedReceipt() = runBlocking {
  var now=0L;var scans=0;var observed=0
  val result=awaitTikTokPublication(
   observe={observed++;VerificationEvidence.impossible("No exact publication")},
   openLatest={scans++;now=180_001;false},foregroundAllowed={true},
   timeoutMs=180_000,pollMs=1,progress={"50%"},monotonicNow={now})
  assertFalse(result.verified);assertEquals(1,scans);assertEquals(0,observed)
 }
}
