package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class ManagerConsultationsEncryptionTest {
    private lateinit var context:Context
    private val ref="ASK-1111111111111111"
    private val other="ASK-2222222222222222"
    private fun prefs()=context.getSharedPreferences("manager_consultations",0)
    private fun alias(ref:String)="amara_consultation_"+ContentHashing.hash(ref)
    private fun row(state:String="WAITING")=JSONObject().put("scope","private-shop").put("contactId","private-customer")
        .put("target","Private Target").put("question","Private delivery question").put("answer","Private answer")
        .put("customerContext","Private thread snapshot").put("answerWorkKey","private-work").put("state",state)
        .put("createdAt",100).put("future_field",JSONObject().put("kept",true))
    @Before fun setup() { context=ApplicationProvider.getApplicationContext();prefs().edit().clear().commit();TestConsultationCodec.clear() }
    private fun store()=ManagerConsultations(context,TestConsultationCodec)
    private fun raw(ref:String)=prefs().getString(ref,null)!!
    @Test fun blankScopeCannotDecryptOrMigratePrivateRecords() {
        val original=row().toString();prefs().edit().putString(ref,original).commit()
        var calls=0
        val denied=object:SecretCodec {
            override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> { calls++;error("must not read") }
            override fun decrypt(alias:String,blob:String,iv:String):CharArray { calls++;error("must not read") }
            override fun deleteAlias(alias:String) { calls++;error("must not delete") }
        }
        val s=ManagerConsultations(context,denied)
        for(scope in listOf(""," ","\n")) { assertTrue(s.waitingReferences(scope).isEmpty());assertTrue(s.pending(scope).isEmpty()) }
        assertEquals(0,calls);assertEquals(original,raw(ref))
        assertThrows(IllegalStateException::class.java) { s.waitingReferences("private-shop") }
        assertEquals(1,calls);assertEquals(original,raw(ref))
    }
    @Test fun newAndUpdatedRecordsContainNoRawCustomerDataAndReopen() {
        val s=store();val key=s.open("source","private-shop","private-customer","Private Target","Private delivery question")
        s.bindContext(key,"Private thread snapshot");s.claim(key,"private-work","Private answer")
        val text=raw(key)
        for(value in listOf("private-shop","private-customer","Private Target","Private delivery question","Private thread snapshot","Private answer","private-work"))assertFalse(text.contains(value))
        assertEquals("CLAIMED",store().get(key)!!.getString("state"))
        assertTrue(store().pending("private-shop").single().contains("delivery unresolved"))
        assertNull(store().claim(key,"second","Replay"))
    }
    @Test fun allLegacyStatesMigrateWithoutChangingFieldsOrReplayHolds() {
        for((i,state) in listOf("WAITING","CLAIMED","NEEDS_REVIEW","ANSWERED").withIndex()) {
            val key="ASK-"+i.toString().padStart(16,'0');val original=row(state)
            prefs().edit().putString(key,original.toString()).commit()
            val decoded=store().get(key)!!
            for(field in original.keys())assertEquals(original.get(field).toString(),decoded.get(field).toString())
            assertEquals(1,JSONObject(raw(key)).getInt("consultation_envelope"))
            assertFalse(raw(key).contains("Private"))
            if(state!="WAITING")assertNull(store().claim(key,"new","Retry"))
        }
    }
    @Test fun encryptionOrWriteFailureLeavesOriginalAndDoesNotReturnPlaintext() {
        val original=row().toString();prefs().edit().putString(ref,original).commit()
        val broken=object:SecretCodec {
            override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> = error("private provider detail")
            override fun decrypt(alias:String,blob:String,iv:String):CharArray=error("private detail")
            override fun deleteAlias(alias:String) {}
        }
        val error=assertThrows(IllegalStateException::class.java) { ManagerConsultations(context,broken).get(ref) }
        assertEquals("CONSULTATION_RECORD_UNAVAILABLE",error.message);assertEquals(original,raw(ref))
        assertThrows(IllegalStateException::class.java) { ManagerConsultations(context,TestConsultationCodec) { _,_ -> false }.get(ref) }
        assertEquals(original,raw(ref))
        assertThrows(IllegalStateException::class.java) { ManagerConsultations(context,TestConsultationCodec) { _,_ -> true }.get(ref) }
        assertEquals(original,raw(ref)) // a false acknowledgement cannot release legacy plaintext
    }
    @Test fun missingKeyBlocksReadsAndNewAdmissionWithoutRegenerationOrDeletion() {
        var encrypts=0
        val counted=object:SecretCodec {
            override fun encrypt(alias:String,plaintext:CharArray)=TestConsultationCodec.encrypt(alias,plaintext).also { encrypts++ }
            override fun decrypt(alias:String,blob:String,iv:String)=TestConsultationCodec.decrypt(alias,blob,iv)
            override fun deleteAlias(alias:String)=TestConsultationCodec.deleteAlias(alias)
        }
        val s=ManagerConsultations(context,counted);val key=s.open("source","private-shop","private-customer","Private Target","Private question")
        val before=raw(key);val count=encrypts;TestConsultationCodec.clear()
        assertThrows(IllegalStateException::class.java) { s.get(key) }
        assertThrows(IllegalStateException::class.java) { s.open("new","other-shop","other-customer","Other","Other question") }
        assertThrows(IllegalStateException::class.java) { s.pending("private-shop") }
        assertEquals(count,encrypts);assertEquals(before,raw(key));assertEquals(1,prefs().all.size)
    }
    @Test fun ciphertextTamperUnknownVersionAndReferenceSwapFailClosed() {
        prefs().edit().putString(ref,row().toString()).commit();store().get(ref)
        val original=raw(ref)
        prefs().edit().putString(other,original).commit()
        assertThrows(IllegalStateException::class.java) { store().get(other) }
        prefs().edit().putString(ref,JSONObject(original).put("consultation_envelope",2).toString()).commit()
        assertThrows(IllegalStateException::class.java) { store().get(ref) }
        prefs().edit().putString(ref,JSONObject(original).put("cipher","invalid").toString()).commit()
        assertThrows(IllegalStateException::class.java) { store().get(ref) }
        val chars=JSONObject().put("reference",ref).put("record",row()).toString().toCharArray()
        val encrypted=TestConsultationCodec.encrypt(alias(other),chars);chars.fill('\u0000')
        prefs().edit().putString(other,JSONObject().put("consultation_envelope",1).put("cipher",encrypted.first).put("iv",encrypted.second).toString()).commit()
        assertThrows(IllegalStateException::class.java) { store().get(other) }
    }
    @Test fun oversizedLegacyContextIsRetainedNotTruncated() {
        val original=row().put("customerContext","x".repeat(70_000)).toString();prefs().edit().putString(ref,original).commit()
        assertThrows(IllegalStateException::class.java) { store().get(ref) }
        assertEquals(original,raw(ref))
    }
    @Test fun mixedMigrationCanResumeAfterRestartAndNoHealthyRowsAreErased() {
        prefs().edit().putString(ref,row("CLAIMED").toString()).putString(other,row("NEEDS_REVIEW").toString()).commit()
        store().get(ref);val first=raw(ref);val second=raw(other)
        val failing=object:SecretCodec {
            override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> = error("temporary")
            override fun decrypt(alias:String,blob:String,iv:String)=TestConsultationCodec.decrypt(alias,blob,iv)
            override fun deleteAlias(alias:String) {}
        }
        assertEquals("CLAIMED",ManagerConsultations(context,failing).get(ref)!!.getString("state"))
        assertThrows(IllegalStateException::class.java) { ManagerConsultations(context,failing).get(other) }
        assertEquals(first,raw(ref));assertEquals(second,raw(other))
        assertEquals("NEEDS_REVIEW",store().get(other)!!.getString("state"));assertEquals(2,store().pending("private-shop").size)
    }
}
