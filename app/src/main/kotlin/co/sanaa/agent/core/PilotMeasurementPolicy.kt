package co.sanaa.agent.core

import android.content.Context

/** Optional pilot measurement is off until owner-approved setup supplies scope and consent.
 * No model, notification or automatic workflow is allowed to grant this configuration.
 * Existing receipts and operational coverage are independent of this switch.
 */
internal object PilotMeasurementPolicy {
    fun enabled(context: Context, scope: String, now: Long = System.currentTimeMillis()): Boolean {
        if (scope.isBlank()) return false
        return runCatching {
            val p = context.getSharedPreferences("pilot_measurement_consent", Context.MODE_PRIVATE)
            p.getBoolean("enabled", false) && p.getString("scope", null) == scope &&
                !p.getString("consent_revision", null).isNullOrBlank() &&
                p.getLong("expires_at", 0) > now
        }.getOrDefault(false)
    }
}
