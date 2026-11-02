package co.sanaa.agent.api

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GroqLimitDiagnosticTest {
    @Test fun quotaDiagnosticsRetainOnlyStructuralCountsAndNeverTheProviderMessage() {
        val raw=JSONObject().put("error",JSONObject().put("message",
            "Rate limit reached for synthetic/model in organization private-org-id on tokens per day (TPD): Limit 200,000, Used 199000, Requested 4500. Private customer content"))
        val result=GroqLimitDiagnostic.read(raw.toString())
        assertEquals("TPD",result.getString("limit_kind"));assertEquals(200000,result.getLong("quota_limit"))
        assertEquals(199000,result.getLong("quota_used"));assertEquals(4500,result.getLong("quota_requested"))
        assertFalse(result.toString().contains("private-org"));assertFalse(result.toString().contains("customer"))
    }
    @Test fun absentOrMalformedProviderBodiesCannotInventAQuotaReason() {
        assertEquals(0,GroqLimitDiagnostic.read("invalid JSON").length())
        assertEquals(0,GroqLimitDiagnostic.read("{}").length())
    }
}
