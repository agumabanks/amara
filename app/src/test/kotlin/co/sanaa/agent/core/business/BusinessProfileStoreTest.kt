package co.sanaa.agent.core.business

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.TerminalShopIdentity
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BusinessProfileStoreTest {
    private lateinit var context: Context
    private val codec = TestCodec()
    @Before fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("business_profile_drafts", Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun store() = BusinessProfileStore(context, codec)
    private fun profile(name: String = "Village Repairs") = JSONObject().put("public_name", name)
        .put("category", "Repair workshop").put("timezone", "Africa/Kampala").put("currency", "UGX")
        .put("offerings", "Bicycle repair — quote required")
    @Test fun terminalImportIsIdempotentAndManualEditsKeepOriginalSourceObservation() {
        val identity=TerminalShopIdentity(22,7,"Signed Shop",System.currentTimeMillis()/1000+120,"synthetic-proof")
        val importer=BusinessProfileStore(context,codec) { identity }
        val imported=importer.importTerminalBusiness()
        assertEquals("Signed Shop",imported.getString("public_name"))
        assertEquals("",imported.getString("timezone"))
        assertEquals("DRAFT",imported.getString("state"))
        val edited=JSONObject(imported.toString()).put("public_name","Owner display name")
            .put("category","Retail").put("timezone","Africa/Kampala").put("currency","UGX")
            .put("source_binding",JSONObject().put("scope","forged-scope"))
        importer.save(edited,1)
        val existing=importer.importTerminalBusiness()
        assertEquals(imported.getString("business_id"),existing.getString("business_id"))
        assertEquals("Owner display name",existing.getString("public_name"))
        assertEquals("22:7",existing.getJSONObject("source_binding").getString("scope"))
        assertEquals("Signed Shop",existing.getJSONObject("source_binding").getString("observed_public_name"))
        assertFalse(existing.toString().contains("synthetic-proof"))
        assertEquals(1,importer.list().size)
    }
    @Test fun manualProfileCannotCreateSignedBusinessBinding() {
        val saved=store().save(profile().put("source_binding",JSONObject().put("scope","22:7")),0)
        assertFalse(saved.has("source_binding"))
    }
    @Test fun failedOrExpiredTerminalProofPreservesExistingDrafts() {
        store().save(profile(),0)
        val expired=BusinessProfileStore(context,codec) {
            TerminalShopIdentity(22,7,"Expired Shop",System.currentTimeMillis()/1000-1,"synthetic-proof")
        }
        assertThrows(IllegalStateException::class.java) { expired.importTerminalBusiness() }
        val missing=BusinessProfileStore(context,codec) { error("signature unavailable") }
        assertThrows(IllegalStateException::class.java) { missing.importTerminalBusiness() }
        assertEquals(1,store().list().size)
    }
    @Test fun deletionIsRevisionBoundIsolatedAndTombstoned() {
        val first=store().save(profile("Business A"),0)
        val second=store().save(profile("Business B"),0)
        val id=first.getString("business_id")
        assertThrows(IllegalStateException::class.java) { store().delete(id,99) }
        assertEquals(2,store().list().size)
        assertTrue(store().delete(id,1))
        assertNull(store().read(id))
        assertEquals(second.getString("business_id"),store().list().single().getString("business_id"))
        assertThrows(IllegalStateException::class.java) { store().save(first,0) }
    }
    @Test fun failedKeyCleanupDoesNotPretendCompleteErasure() {
        val saved=store().save(profile(),0);codec.failDelete=true
        assertFalse(store().delete(saved.getString("business_id"),1))
        assertTrue(store().list().isEmpty())
        assertThrows(IllegalStateException::class.java) { store().save(saved,0) }
    }
    @Test fun staleCiphertextCannotResurrectATombstonedDraftAfterUncertainKeyCleanup() {
        val saved=store().save(profile(),0);val id=saved.getString("business_id")
        val prefs=context.getSharedPreferences("business_profile_drafts",0)
        val ciphertext=prefs.getString(id,null)!!
        codec.failDelete=true;assertFalse(store().delete(id,1))
        prefs.edit().putString(id,ciphertext).putStringSet("ids",setOf(id)).commit()
        assertNull(store().read(id))
        assertThrows(IllegalStateException::class.java) { store().list() }
    }
    @Test fun encryptedDraftSurvivesReopenWithoutGrantingAuthority() {
        val saved = store().save(profile().put("state", "ACTIVE").put("enabled", true), 0)
        val id = saved.getString("business_id")
        assertEquals("DRAFT", store().read(id)!!.getString("state"))
        assertFalse(saved.has("enabled"))
        assertEquals(1, store().list().size)
        val disk = context.getSharedPreferences("business_profile_drafts", 0).all.toString()
        assertFalse(disk.contains("Village Repairs"))
        assertFalse(disk.contains("Bicycle repair"))
    }
    @Test fun businessesAndReturnedSnapshotsAreIsolated() {
        val a = store().save(profile("Business A"), 0)
        val b = store().save(profile("Business B"), 0)
        a.put("public_name", "Tampered")
        assertEquals("Business A", store().read(a.getString("business_id"))!!.getString("public_name"))
        assertEquals("Business B", store().read(b.getString("business_id"))!!.getString("public_name"))
    }
    @Test fun staleCorrectionCannotOverwriteNewerOwnerEdit() {
        val first = store().save(profile(), 0)
        val second = store().save(JSONObject(first.toString()).put("public_name", "New name"), 1)
        assertEquals(2, second.getInt("revision"))
        assertThrows(IllegalStateException::class.java) { store().save(first.put("public_name", "Old name"), 1) }
        assertEquals("New name", store().read(first.getString("business_id"))!!.getString("public_name"))
    }
    @Test fun lostKeyDoesNotOverwriteOrCreateAnEmptyProfile() {
        val first = store().save(profile(), 0)
        codec.failDecrypt = true
        assertThrows(Exception::class.java) { store().save(first.put("public_name", "Replacement"), 1) }
        assertThrows(Exception::class.java) { store().list() }
        codec.failDecrypt = false
        assertEquals("Village Repairs", store().list().single().getString("public_name"))
    }
    @Test fun encryptionFailurePreservesPreviousRevision() {
        val first = store().save(profile(), 0)
        codec.failEncrypt = true
        assertThrows(Exception::class.java) { store().save(first.put("public_name", "Changed"), 1) }
        codec.failEncrypt = false
        assertEquals(1, store().list().single().getInt("revision"))
    }
    @Test fun invalidFieldsAreRejectedBeforePersistence() {
        for (input in listOf(profile(""), profile().put("timezone", "Invalid/Zone"),
            profile().put("currency", "INVALID"), profile().put("offerings", "x".repeat(33000)),
            profile().put("description", JSONObject()))) {
            assertThrows(Exception::class.java) { store().save(input, 0) }
        }
        assertTrue(store().list().isEmpty())
    }
    @Test fun missingIndexedRecordCannotBeSilentlyReplaced() {
        val first = store().save(profile(), 0)
        context.getSharedPreferences("business_profile_drafts", 0).edit().remove(first.getString("business_id")).commit()
        assertThrows(IllegalStateException::class.java) { store().save(first, 0) }
        assertThrows(IllegalStateException::class.java) { store().list() }
    }
    @Test fun unicodeContentUsesByteBoundRatherThanCharacterBound() {
        assertThrows(IllegalArgumentException::class.java) {
            store().save(profile().put("description", "界".repeat(12000)), 0)
        }
        assertTrue(store().list().isEmpty())
    }
    @Test fun capacityIsBoundedWithoutLosingExistingProfiles() {
        repeat(10) { store().save(profile("Business $it"), 0) }
        assertThrows(IllegalStateException::class.java) { store().save(profile("Overflow"), 0) }
        assertEquals(10, store().list().size)
    }
    @Test fun unknownBusinessCannotReturnAnotherBusiness() {
        store().save(profile(), 0)
        assertNull(store().read("00000000-0000-0000-0000-000000000000"))
        assertThrows(IllegalArgumentException::class.java) { store().read("wrong-business") }
    }
    private class TestCodec: SecretCodec {
        private val keys = mutableMapOf<String, javax.crypto.SecretKey>()
        var failEncrypt = false
        var failDecrypt = false
        var failDelete = false
        override fun encrypt(alias: String, plaintext: CharArray): Pair<String, String> {
            check(!failEncrypt)
            val key = keys.getOrPut(alias) { KeyGenerator.getInstance("AES").apply { init(128) }.generateKey() }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
            return Base64.getEncoder().encodeToString(cipher.doFinal(String(plaintext).toByteArray())) to
                Base64.getEncoder().encodeToString(cipher.iv)
        }
        override fun decrypt(alias: String, blob: String, iv: String): CharArray {
            check(!failDecrypt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, keys.getValue(alias), GCMParameterSpec(128, Base64.getDecoder().decode(iv)))
            }
            return String(cipher.doFinal(Base64.getDecoder().decode(blob))).toCharArray()
        }
        override fun deleteAlias(alias: String) { check(!failDelete);keys.remove(alias) }
    }
}
