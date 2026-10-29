package co.sanaa.agent.core.business

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.AmaraMemory
import co.sanaa.agent.core.SecretCodec
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class BusinessMarketingArchiveTest {
    private lateinit var context:Context
    private val first="00000000-0000-4000-8000-000000000001"
    private val second="00000000-0000-4000-8000-000000000002"
    private val aliases=mutableSetOf<String>()
    private val codec=object:SecretCodec {
        override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> {
            aliases.add(alias);return Base64.getEncoder().encodeToString(String(plaintext).toByteArray()) to "synthetic"
        }
        override fun decrypt(alias:String,blob:String,iv:String):CharArray {
            check(alias in aliases);return String(Base64.getDecoder().decode(blob)).toCharArray()
        }
        override fun deleteAlias(alias:String) { aliases.remove(alias) }
    }
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext();context.deleteDatabase(AmaraMemory.DATABASE_NAME)
        context.getSharedPreferences("business_profile_drafts",0).edit().clear().commit();aliases.clear()
    }
    private fun archive()=BusinessFactArchive(context,codec,"business-marketing-draft")
    private fun draft(id:String)=JSONObject().put("business_id",id).put("status","UNREVIEWED_DRAFT").put("body","Synthetic public copy")
    @Test fun historyIsBusinessAndArtifactKindScopedAndKeepsAuditRows() {
        repeat(12) { archive().append(first,draft(first).put("sequence",it),null,1000L+it) }
        archive().append(second,draft(second),null,2000)
        BusinessFactArchive(context,codec).append(first,JSONObject().put("business_id",first).put("fields",JSONObject()),null,3000)
        val recent=archive().recent(first)
        assertEquals(10,recent.size);assertEquals(11,archive().read(first,recent.first()).getInt("sequence"))
        assertEquals(1,archive().recent(second).size)
        assertThrows(IllegalStateException::class.java) { archive().read(second,recent.first()) }
        AmaraMemory(context).use { memory ->
            memory.readableDatabase.rawQuery("SELECT COUNT(*) FROM artifact_revisions WHERE artifact_id=?",arrayOf("business-marketing-draft:$first")).use {
                it.moveToFirst();assertEquals(12,it.getInt(0))
            }
            memory.readableDatabase.rawQuery("SELECT author FROM artifact_revisions WHERE id=?",arrayOf(recent.first().id.toString())).use {
                assertTrue(it.moveToFirst());assertEquals("configured-model-unreviewed",it.getString(0))
            }
        }
    }
    @Test fun investigationHistoryIsSeparateUnreviewedAndTenantBound() {
        val id=co.sanaa.agent.core.ContentHashing.hash("synthetic:scope")
        val store=BusinessFactArchive(context,codec,"learning-investigation")
        val value=JSONObject().put("business_id",id).put("status","UNREVIEWED_INVESTIGATION").put("automatic_changes",false)
        val ref=store.append(id,value,null,1000)
        assertEquals("UNREVIEWED_INVESTIGATION",store.read(id,ref).getString("status"))
        assertTrue(archive().recent(id).isEmpty());assertTrue(BusinessFactArchive(context,codec).recent(id).isEmpty())
        assertThrows(IllegalStateException::class.java) { store.read(second,ref) }
        AmaraMemory(context).use { memory ->
            memory.readableDatabase.rawQuery("SELECT spec_json,author FROM artifact_revisions WHERE id=?",arrayOf(ref.id.toString())).use {
                assertTrue(it.moveToFirst());assertFalse(it.getString(0).contains("UNREVIEWED_INVESTIGATION"))
                assertEquals("configured-model-unreviewed",it.getString(1))
            }
        }
    }
    @Test fun retainedDraftFreshnessExpiresAndNeverMatchesMissingReview() {
        val start=1_800_000_000_000L
        var now=start
        val profiles=BusinessProfileStore(context,codec)
        val profile=profiles.save(JSONObject().put("business_id",first).put("public_name","Workshop").put("category","Repairs")
            .put("timezone","Africa/Kampala").put("currency","UGX"),0)
        val reviewed=profiles.reviewFacts(first,profile.getInt("revision"),1,start)
        val revision=reviewed.getInt("revision")
        val knowledge=profiles.draftKnowledge(first,revision,start)
        val hash=co.sanaa.agent.core.ContentHashing.hash(knowledge.toString())
        archive().append(first,draft(first).put("profile_revision",revision).put("facts_hash",hash)
            .put("external_actions_authorized",false),null,start)
        val service=BusinessMarketingService(context,codec,co.sanaa.agent.core.SecureConfig(context,false)) { now }
        fun current()=service.recent(first,revision).getJSONArray("drafts").getJSONObject(0).getBoolean("current_facts")
        assertTrue(current())
        now=start+86_400_000L-1;assertTrue(current())
        now++;assertFalse(current())
        archive().append(first,draft(first).put("profile_revision",revision).put("facts_hash","")
            .put("external_actions_authorized",false),null,now)
        assertFalse(current())
        assertThrows(IllegalStateException::class.java) { service.recent(first,revision+1) }
    }
    @Test fun deletingProfileKeyCannotExposeItsDraftArchive() {
        val profiles=BusinessProfileStore(context,codec)
        val profile=profiles.save(JSONObject().put("business_id",first).put("public_name","Workshop").put("category","Repairs")
            .put("timezone","Africa/Kampala").put("currency","UGX"),0)
        val ref=archive().append(first,draft(first),null,1000)
        assertEquals("Synthetic public copy",archive().read(first,ref).getString("body"))
        assertTrue(profiles.delete(first,profile.getInt("revision")))
        assertNull(profiles.read(first))
        assertThrows(IllegalStateException::class.java) { archive().read(first,ref) }
    }
}
