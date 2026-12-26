package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class PilotMeasurementPolicyTest {
    @Test fun defaultOffAndRequiresExactUnexpiredConsent() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val p = c.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE)
        p.edit().clear().commit()
        assertFalse(PilotMeasurementPolicy.enabled(c, "business", 1000))
        p.edit().putBoolean("enabled", true).putString("scope", "business")
            .putLong("expires_at", 2000).commit()
        assertFalse(PilotMeasurementPolicy.enabled(c, "business", 1000))
        p.edit().putString("consent_revision", "approved-v1").commit()
        assertTrue(PilotMeasurementPolicy.enabled(c, "business", 1000))
        assertFalse(PilotMeasurementPolicy.enabled(c, "other", 1000))
        assertFalse(PilotMeasurementPolicy.enabled(c, "", 1000))
        assertFalse(PilotMeasurementPolicy.enabled(c, "business", 2000))
        p.edit().putBoolean("enabled", false).commit()
        assertFalse(PilotMeasurementPolicy.enabled(c, "business", 1000))
    }
}
