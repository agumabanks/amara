package co.sanaa.agent.core.shorts
import org.junit.Assert.*
import org.junit.Test
class SilentOriginalShortTest {
 @Test fun onlyExplicitSilentOriginalPortraitIsAccepted() {
  val silent=ShortsMediaInspector.Tracks(12_000_000,0,720,1280)
  assertFalse(silent.readyForImport());assertTrue(silent.readyForImport(true))
  assertFalse(silent.copy(width=1920,height=1080).readyForImport(true))
  assertFalse(silent.copy(videoDurationUs=0).readyForImport(true))
  assertFalse(silent.copy(audioDurationUs=1_000_000).readyForImport(true))
  assertTrue(silent.copy(audioDurationUs=12_000_000).readyForImport())
 }
}
