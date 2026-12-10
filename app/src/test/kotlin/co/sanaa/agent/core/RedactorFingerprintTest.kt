package co.sanaa.agent.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.MessageDigest
import java.util.Locale

class RedactorFingerprintTest {
    @Test fun `fast fingerprint preserves existing receipt and redaction identities`() {
        val examples = listOf("", "PIN: 123456", "Bearer abcdefghijklmnopqrstuvwxyz", "256700000000", "Amara — 你好", "x".repeat(4096))
        for (value in examples) {
            val legacy = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
                .joinToString("") { String.format(Locale.ROOT, "%02x", it) }.take(8)
            assertEquals(legacy, Redactor.fingerprint(value))
        }
        assertEquals("e3b0c442", Redactor.fingerprint(""))
    }
}
