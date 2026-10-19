package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class SokoStaffPinSurfacePolicyTest {
 @Test fun storedStaffPinIsRestrictedToItsSingleTerminalLoginField() {
  assertTrue(SokoStaffPinSurfacePolicy.allowed("com.soko24.soko_seller_terminal",listOf("Staff Login","Staff PIN","Sign in"),true))
  assertFalse(SokoStaffPinSurfacePolicy.allowed("co.sanaa.agent",listOf("Staff Login"),true))
  assertFalse(SokoStaffPinSurfacePolicy.allowed("com.soko24.soko_seller_terminal",listOf("Staff Login"),false))
  assertFalse(SokoStaffPinSurfacePolicy.allowed("com.soko24.soko_seller_terminal",listOf("Point of Sale"),true))
 }
 @Test fun accountSignInOtpAndMixedStaleLoginMarkersNeverReceiveStaffPin() {
  for(label in listOf("Enter your phone number","Enter verification code","One-time password","OTP","Captcha","Biometric"))
   assertFalse(label,SokoStaffPinSurfacePolicy.allowed("com.soko24.soko_seller_terminal",listOf("Staff Login",label),true))
 }
}
