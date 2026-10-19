package co.sanaa.agent.core
import org.junit.Assert.*
import org.junit.After
import org.junit.Test
class OwnerDeviceRequestTest {
    @After fun cleanup() { OwnerDeviceRequest.clear();DeviceActivityMonitor.resetForTest() }
    @Test fun countdownExpiresAndNewInteractionExtendsItWithoutGrantingControl() {
        OwnerDeviceRequest.waiting(31_000,1_000)
        assertEquals(30,OwnerDeviceRequest.secondsRemaining(1_000,0))
        assertEquals(20,OwnerDeviceRequest.secondsRemaining(11_000,0))
        assertEquals(30,OwnerDeviceRequest.secondsRemaining(11_000,30_000))
        assertEquals(0,OwnerDeviceRequest.secondsRemaining(31_000,0))
        assertNull(OwnerDeviceRequest.secondsRemaining(46_001,0))
    }
    @Test fun clearedOrUnobservedRequestCannotShowAStaleNotice() {
        assertNull(OwnerDeviceRequest.secondsRemaining(1_000,0))
        OwnerDeviceRequest.waiting(31_000,1_000)
        OwnerDeviceRequest.clear()
        assertNull(OwnerDeviceRequest.secondsRemaining(2_000,0))
    }
}
