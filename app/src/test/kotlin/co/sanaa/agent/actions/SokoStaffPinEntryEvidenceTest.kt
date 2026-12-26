package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class SokoStaffPinEntryEvidenceTest {
 @Test fun placeholderOrEmptyWidgetCannotAuthorizeASubmission() {
  assertFalse(SokoStaffPinEntryEvidence.matches("PIN","1234"))
  assertFalse(SokoStaffPinEntryEvidence.matches("","1234"))
  assertFalse(SokoStaffPinEntryEvidence.matches("•••","1234"))
 }
 @Test fun exactOrFullyMaskedPreparedValueIsRecognizedLocally() {
  assertTrue(SokoStaffPinEntryEvidence.matches("1234","1234"))
  assertTrue(SokoStaffPinEntryEvidence.matches("••••","1234"))
  assertFalse(SokoStaffPinEntryEvidence.matches("5678","1234"))
 }
}
