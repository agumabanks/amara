package co.sanaa.agent.core
import org.junit.Assert.*
import org.junit.Test
class UiStartupWindowTest {
 @Test fun startupDeferralExpiresAndNeverSurvivesClockReset() {
  UiStartupWindow.begin(100_000)
  assertTrue(UiStartupWindow.active(100_000));assertTrue(UiStartupWindow.active(119_999))
  assertFalse(UiStartupWindow.active(120_000));assertFalse(UiStartupWindow.active(0))
 }
}
