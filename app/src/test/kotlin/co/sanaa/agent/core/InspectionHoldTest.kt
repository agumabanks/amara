package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.work.InspectionHold
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InspectionHoldTest {
    @Test fun restartReleaseAndExpiryAreDurableAndBounded() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var at = 1000000L
        InspectionHold(context) { at }.pause(Long.MAX_VALUE)
        assertTrue(InspectionHold(context) { at }.active())
        at += InspectionHold.MAX_MS - 1
        assertTrue(InspectionHold(context) { at }.active())
        at++
        assertFalse(InspectionHold(context) { at }.active())
        val hold = InspectionHold(context) { at }
        hold.pause(10000)
        hold.pause(0)
        assertFalse(InspectionHold(context) { at }.active())
        hold.pause(10000)
        at--
        assertFalse(InspectionHold(context) { at }.active())
    }
}
