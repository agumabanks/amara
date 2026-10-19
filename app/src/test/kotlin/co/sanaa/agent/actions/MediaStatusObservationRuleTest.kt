package co.sanaa.agent.actions

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaStatusObservationRuleTest {
    @Test fun shareEditorAndWrongAppNeverProvePublication() {
        assertFalse(MediaStatusObservationRule.evaluate("com.whatsapp", true, true, true, true).verified)
        assertFalse(MediaStatusObservationRule.evaluate("com.whatsapp", true, true, false, true).verified)
        assertFalse(MediaStatusObservationRule.evaluate("com.whatsapp", false, true, false, false).verified)
        assertFalse(MediaStatusObservationRule.evaluate("com.zhiliaoapp.musically", true, true, false, false).verified)
        assertFalse(MediaStatusObservationRule.evaluate("com.whatsapp", true, true, false, false).verified)
        assertTrue(MediaStatusObservationRule.evaluate("com.whatsapp", true, true, false, false, true).verified)
    }
    @Test fun oldOrMissingTimestampCannotProveNewStatus() {
        assertFalse(MediaStatusFreshness.matches(listOf("Just now"), 0, 100_000))
        assertFalse(MediaStatusFreshness.matches(listOf("Just now"), 1_000, 130_000))
        assertFalse(MediaStatusFreshness.matches(listOf("Yesterday", "My status"), 1_000, 10_000))
        assertTrue(MediaStatusFreshness.matches(listOf("My status", "Just now"), 1_000, 10_000))
        assertFalse(MediaStatusFreshness.matches(listOf("1 minute ago"), 1_000, 10_000))
        assertTrue(MediaStatusFreshness.matches(listOf("1 minute ago"), 1_000, 70_000))
    }
}
