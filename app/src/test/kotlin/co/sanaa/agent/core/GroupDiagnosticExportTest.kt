package co.sanaa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WG-01: Tests for redaction/allowlist and DUMP enforcement.
 */
class GroupDiagnosticExportTest {

    @Test
    fun `export contains only allowlisted fields`() {
        val export = GroupDiagnosticExport.GroupDiagnosticRecord(
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            whatsappVersion = "2.26.36.74",
            enabled = true,
            listen = true,
            reply = true,
            promote = true,
            paused = false,
            reasonCode = "PRE_SEND_TRANSIENT",
            lastAttempt = 1000L,
            lastSuccess = 2000L,
            nextDue = 3000L,
            nextRecovery = 0L,
            lastWorkKeyHash = "hash:work",
            lastEffectIdHash = "hash:effect",
            persistedState = "ACTIVE",
            dispatchState = "NOT_STARTED",
            dispatchProven = false,
            reconciliationStatus = "NO_UNCERTAIN_EFFECT",
            reconciliationCount = 0,
            candidateCount = 1,
            selectorStage = "exact_match",
            accessibilityReady = true,
            readinessState = "READY",
            unresolvedEffectCount = 2,
            directoryMatchCount = 1,
            directoryAmbiguity = "UNIQUE",
            lastCheckPassed = true,
            lastCheckAt = 4000L,
            reservedDestination = true
        )
        val json = export.toJson()
        assertEquals(2, json.getInt("unresolvedEffectCount"))
        assertEquals(1, json.getInt("directoryMatchCount"))
        assertTrue(json.getBoolean("lastCheckPassed"))
        assertEquals(4000L, json.getLong("lastCheckAt"))
        assertTrue(json.getBoolean("reservedDestination"))
        // Verify allowlisted fields are present
        assertTrue(json.has("groupIdHash"))
        assertTrue(json.has("shopScopeHash"))
        assertTrue(json.has("targetPackage"))
        assertTrue(json.has("whatsappVersion"))
        assertTrue(json.has("enabled"))
        assertTrue(json.has("listen"))
        assertTrue(json.has("reply"))
        assertTrue(json.has("promote"))
        assertTrue(json.has("paused"))
        assertTrue(json.has("reasonCode"))
        assertTrue(json.has("persistedState"))
        assertTrue(json.has("dispatchState"))
        assertTrue(json.has("dispatchProven"))
        assertTrue(json.has("reconciliationStatus"))
        assertTrue(json.has("reconciliationCount"))
        assertTrue(json.has("candidateInfo"))
        assertTrue(json.has("accessibilityReady"))
        assertTrue(json.has("readinessState"))
    }

    @Test
    fun `export does not contain forbidden fields`() {
        val export = GroupDiagnosticExport.GroupDiagnosticRecord(
            groupIdHash = "hash:group",
            shopScopeHash = "hash:shop",
            targetPackage = "com.whatsapp",
            whatsappVersion = "2.26.36.74",
            enabled = true,
            listen = true,
            reply = true,
            promote = true,
            paused = false,
            reasonCode = "PRE_SEND_TRANSIENT",
            lastAttempt = 1000L,
            lastSuccess = 2000L,
            nextDue = 3000L,
            nextRecovery = 0L,
            lastWorkKeyHash = "hash:work",
            lastEffectIdHash = "hash:effect",
            persistedState = "ACTIVE",
            dispatchState = "NOT_STARTED",
            dispatchProven = false,
            reconciliationStatus = "NO_UNCERTAIN_EFFECT",
            reconciliationCount = 0,
            candidateCount = 1,
            selectorStage = "exact_match",
            accessibilityReady = true,
            readinessState = "READY"
        )
        val jsonString = export.toJson().toString()
        // Verify no forbidden data is present
        assertFalse("Must not contain group names", jsonString.contains("group_name"))
        assertFalse("Must not contain captions", jsonString.contains("caption"))
        assertFalse("Must not contain message text", jsonString.contains("message"))
        assertFalse("Must not contain URLs", jsonString.contains("http"))
        assertFalse("Must not contain credentials", jsonString.contains("password"))
        assertFalse("Must not contain tokens", jsonString.contains("token"))
    }

    @Test
    fun `buildExport produces valid structure`() {
        val export = GroupDiagnosticExport()
        val groups = listOf(
            GroupDiagnosticExport.GroupDiagnosticRecord(
                groupIdHash = "hash:group1",
                shopScopeHash = "hash:shop1",
                targetPackage = "com.whatsapp",
                whatsappVersion = "2.26.36.74",
                enabled = true,
                listen = true,
                reply = true,
                promote = true,
                paused = false,
                reasonCode = "VERIFIED",
                lastAttempt = 1000L,
                lastSuccess = 2000L,
                nextDue = 3000L,
                nextRecovery = 0L,
                lastWorkKeyHash = "hash:work1",
                lastEffectIdHash = "hash:effect1",
                persistedState = "ACTIVE",
                dispatchState = "VERIFIED",
                dispatchProven = true,
                reconciliationStatus = "NO_UNCERTAIN_EFFECT",
                reconciliationCount = 0,
                candidateCount = 1,
                selectorStage = "exact_match",
                accessibilityReady = true,
                readinessState = "READY"
            )
        )
        val metadata = GroupDiagnosticExport.ExportMetadata(
            packageVersion = "0.10.77",
            buildSegment = "test",
            observationStart = System.currentTimeMillis() - 86400000L,
            observationEnd = System.currentTimeMillis(),
            deviceModel = "TestDevice",
            androidVersion = "11"
        )
        val result = export.buildExport(groups, metadata, mapOf("local" to GroupDiagnosticExport.ReadinessState.READY))
        assertEquals(1, result.getInt("groupCount"))
        assertTrue(result.has("groups"))
        assertTrue(result.has("summary"))
        assertTrue(result.has("readiness"))
        assertTrue(result.has("buildInfo"))
        val bounded = export.buildExport(List(501) { groups.single() }, metadata, emptyMap())
        assertEquals(500, bounded.getJSONArray("groups").length())
        assertEquals(501, bounded.getInt("totalGroupCount"))
        assertTrue(bounded.getBoolean("truncated"))
        val unknown = groups.single().copy(shopScopeHash = null, candidateCount = null).toJson()
        assertTrue(unknown.isNull("shopScopeHash"))
        assertTrue(unknown.getJSONObject("candidateInfo").isNull("count"))
    }

    @Test
    fun `readiness states cover all device conditions`() {
        // Verify all expected readiness states exist
        val states = GroupDiagnosticExport.ReadinessState.values()
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.READY))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.ACCESSIBILITY_OFF))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.ACCESSIBILITY_UNBOUND))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.ACCESSIBILITY_CRASHED))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.WHATSAPP_MISSING))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.WHATSAPP_NO_ACCOUNT))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.PERMISSION_REVOKED))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.UNSUPPORTED_PACKAGE))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.AUTOPILOT_OFF))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.FEATURE_OFF))
        assertTrue(states.contains(GroupDiagnosticExport.ReadinessState.GROUP_HOLD))
    }

    @Test
    fun `max groups constant is bounded`() {
        assertTrue(GroupDiagnosticExport.MAX_GROUPS <= 500)
    }
}
