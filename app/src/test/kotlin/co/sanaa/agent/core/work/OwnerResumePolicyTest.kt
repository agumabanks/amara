package co.sanaa.agent.core.work
import org.junit.Assert.*
import org.junit.Test
class OwnerResumePolicyTest {
 @Test fun actualPauseResumesOnce() { assertTrue(OwnerResumePolicy.needsCalibration(100,200,0));assertFalse(OwnerResumePolicy.needsCalibration(100,200,200)) }
 @Test fun startupAndOffDoNotResume() { assertFalse(OwnerResumePolicy.needsCalibration(0,200,0));assertFalse(OwnerResumePolicy.needsCalibration(200,100,0)) }
}
