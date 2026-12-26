package co.sanaa.agent.core.business

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecretCodec
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BusinessDraftConsentTest {
    private lateinit var context:Context
    private val id="00000000-0000-4000-8000-000000000001"
    private val now=1_800_000_000_000L
    private val codec=object:SecretCodec {
        override fun encrypt(alias:String,plaintext:CharArray)=Base64.getEncoder().encodeToString(String(plaintext).toByteArray()) to "synthetic"
        override fun decrypt(alias:String,blob:String,iv:String)=String(Base64.getDecoder().decode(blob)).toCharArray()
        override fun deleteAlias(alias:String) {}
    }
    private fun store()=BusinessDraftConsent(context,codec)
    private fun scope()=BusinessDraftConsent.Scope(id,2,"a".repeat(64),"https://api.groq.com/openai/v1/chat/completions","synthetic-model")
    @Before fun setup() { context=ApplicationProvider.getApplicationContext();context.getSharedPreferences("business_draft_consent",0).edit().clear().commit() }
    @Test fun consentDefaultsOffAndReopensOnlyForExactScope() {
        assertFalse(store().permits(scope(),now=now));assertEquals(0,store().generation(id))
        assertEquals(1,store().grant(scope(),0,7,now))
        assertTrue(store().permits(scope(),1,now+1))
        assertFalse(store().permits(scope().copy(profileRevision=3),now=now+1))
        assertFalse(store().permits(scope().copy(factsHash="b".repeat(64)),now=now+1))
        assertFalse(store().permits(scope().copy(model="different-model"),now=now+1))
        assertFalse(store().permits(scope().copy(businessId="00000000-0000-4000-8000-000000000002"),now=now+1))
    }
    @Test fun expiryClockRollbackAndGenerationMismatchDeny() {
        store().grant(scope(),0,1,now)
        assertFalse(store().permits(scope(),1,now-1))
        assertFalse(store().permits(scope(),1,now+86_400_000L))
        assertFalse(store().permits(scope(),2,now+1))
    }
    @Test fun revokeInvalidatesPendingGrantAndNeedsNoDecryption() {
        store().grant(scope(),0,7,now)
        val before=store().generation(id)
        context.getSharedPreferences("business_draft_consent",0).edit().putString(id,"corrupt").commit()
        assertFalse(store().permits(scope(),now=now+1))
        assertEquals(2,store().revoke(id))
        assertThrows(IllegalStateException::class.java) { store().grant(scope(),before,7,now+2) }
        assertFalse(store().permits(scope(),now=now+3))
    }
    @Test fun unsupportedProcessorAndUnboundedValidityAreRejected() {
        for(endpoint in listOf("http://api.groq.com/openai/v1/chat/completions","https://evil.example/model","https://api.groq.com/openai/v1/chat/completions?token=secret"))
            assertThrows(IllegalArgumentException::class.java) { scope().copy(endpoint=endpoint) }
        for(days in listOf(0,31))assertThrows(IllegalArgumentException::class.java) { store().grant(scope(),0,days,now) }
        assertEquals(0,store().generation(id))
    }
}
