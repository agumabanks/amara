package co.sanaa.agent.actions
internal object SokoStaffPinSurfacePolicy {
 fun allowed(packageName:String,labels:List<String>,singleEditable:Boolean):Boolean =
  packageName=="com.soko24.soko_seller_terminal" && singleEditable &&
   labels.any { it.contains("Staff Login",true) } &&
   labels.none { Regex("(?i)enter your phone number|verification code|one[- ]time|\\bOTP\\b|authentication code|captcha|biometric").containsMatchIn(it) }
}
