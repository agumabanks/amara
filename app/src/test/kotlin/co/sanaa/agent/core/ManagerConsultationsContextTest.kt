package co.sanaa.agent.core
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerConsultationsContextTest {
    @Test fun aRepeatedQuestionKeepsOneCaseAndOriginalContext() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.getSharedPreferences("manager_consultations",0).edit().clear().commit()
        val store=ManagerConsultations(c,co.sanaa.agent.core.TestConsultationCodec)
        val ref=store.open("inbound1","shop","contact","target","Can you correct the date?")
        store.bindContext(ref,"original thread")
        assertEquals(ref,store.open("inbound2","shop","contact","target","Can you correct the date?"))
        store.bindContext(ref,"changed thread")
        assertEquals("original thread",store.get(ref)!!.optString("customerContext"))
        store.updateAfterVerifiedReply("other-shop","contact","Can you correct the date?","wrong context")
        assertEquals("original thread",store.get(ref)!!.optString("customerContext"))
        store.updateAfterVerifiedReply("shop","contact","Can you correct the date?","verified acknowledgement context")
        assertEquals("verified acknowledgement context",store.get(ref)!!.optString("customerContext"))
        assertEquals(1,store.pending("shop").size)
        assertTrue(store.pending("other-shop").isEmpty())
    }
}
