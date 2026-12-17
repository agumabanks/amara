package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.modules.AmaraAdSpec
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class AdStudioLibraryTest {
    @Test fun businessIsolationAndUnknownReceiptArePreservedWithoutExposingWorkKeysOrPaths() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase(AmaraMemory.DATABASE_NAME)
        c.getSharedPreferences("ad_studio_library",Context.MODE_PRIVATE).edit().clear().commit()
        AmaraMemory(c).use {memory ->
            val file=File(File(c.filesDir,"whatsapp-bound-media").apply{mkdirs()},"a".repeat(64)+".jpg").apply {writeBytes(byteArrayOf(1,2,3))}
            val gallery=AdStudioLibrary(c);val ad=AmaraAdSpec("Office chair","UGX 100,000",null,"Example Shop")
            gallery.record("7:8","unknown-work-key",file,ad,"Public ad caption")
            memory.upsertSideEffectTransaction(SideEffectTransaction("unknown-work-key",CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
                "status","hash",null,SideEffectState.UNCERTAIN,1,2,"unverified"))
            val row=gallery.list("7:8",memory).getJSONObject(0)
            assertEquals("UNCERTAIN",row.getString("delivery"));assertFalse(row.has("file"));assertFalse(row.has("key"))
            assertEquals(0,gallery.list("7:9",memory).length())
            assertThrows(NoSuchElementException::class.java) {gallery.file("7:9",row.getString("id"))}
            assertEquals(file.canonicalFile,gallery.file("7:8",row.getString("id")).canonicalFile)
            assertEquals(SideEffectState.UNCERTAIN,memory.findSideEffectTransaction("unknown-work-key")!!.state)
        }
    }
    @Test fun kineticHistoryUsesTenVerifiedShopTikToksInDeliveryOrder() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.deleteDatabase(AmaraMemory.DATABASE_NAME)
        c.getSharedPreferences("ad_studio_library",Context.MODE_PRIVATE).edit().clear().commit()
        val gallery=AdStudioLibrary(c)
        val file=File(c.cacheDir,"test.mp4").apply { writeBytes(byteArrayOf(1)) }
        AmaraMemory(c).use { memory ->
            for(i in 15 downTo 1) {
                val ad=AmaraAdSpec("Chair","1,000/=",null,"Shop",template="style-$i",
                    studio=org.json.JSONObject().put("channel",if(i==14) "status" else "tiktok"))
                gallery.record(if(i==13)"7:9" else "7:8","work$i",file,ad,"")
                val capability=if(i==12)CapabilityIds.POST_WHATSAPP_MEDIA_STATUS else CapabilityIds.POST_TIKTOK
                val state=if(i==15) SideEffectState.UNCERTAIN else SideEffectState.VERIFIED
                memory.upsertSideEffectTransaction(SideEffectTransaction("work$i",capability,"target","hash",
                    null,state,1,i.toLong()+1,"result"))
            }
        }
        assertEquals((11 downTo 2).map { "style-$it" },gallery.recentTikTok("7:8"))
        assertEquals(listOf("style-13"),gallery.recentTikTok("7:9"))
    }
    @Test fun performanceRequiresTheRightShopListingChannelVerifiedPostAndDirectSale() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        c.deleteDatabase(AmaraMemory.DATABASE_NAME)
        c.getSharedPreferences("ad_studio_library",Context.MODE_PRIVATE).edit().clear().commit()
        val gallery = AdStudioLibrary(c)
        val file = File(c.cacheDir,"test.jpg").apply { writeBytes(byteArrayOf(1)) }
        val ad = AmaraAdSpec("Studio chair","UGX 1,000",null,"Example shop",template="depth-3d",
            studio=org.json.JSONObject().put("channel","status").put("product_listing_id","17"))
        gallery.record("7:8","work1",file,ad,"Example")
        assertTrue(gallery.performance("7:8","status","17").isEmpty())
        AmaraMemory(c).use { memory ->
            memory.upsertSideEffectTransaction(SideEffectTransaction("work1",CapabilityIds.POST_WHATSAPP_MEDIA_STATUS,
                "status","hash",null,SideEffectState.VERIFIED,1,2,"verified"))
            assertTrue(gallery.performance("7:8","status","17").getValue("depth-3d") < 0)
            memory.writableDatabase.execSQL("""INSERT INTO revenue_sales
                (unique_key,evidence_kind,sale_ref,contact_key,product_ref,amount_ugx,occurred_at,recorded_at)
                VALUES ('sale1','SOKO_ORDER','order1','contact1','17',1000,3,4)""")
            memory.writableDatabase.execSQL("""INSERT INTO revenue_attributions
                (sale_unique_key,label,rule_type,window_ms,campaign_ref,confidence,recorded_at)
                VALUES ('sale1','DIRECT','test',10000,'work1',1,5)""")
            assertTrue(gallery.performance("7:8","status","17").getValue("depth-3d") > 0)
            assertTrue(gallery.performance("7:9","status","17").isEmpty())
            assertTrue(gallery.performance("7:8","status","18").isEmpty())
            assertTrue(gallery.performance("7:8","groups","17").isEmpty())
            memory.writableDatabase.execSQL("UPDATE revenue_sales SET state='REFUNDED' WHERE unique_key='sale1'")
            assertTrue(gallery.performance("7:8","status","17").getValue("depth-3d") < 0)
        }
    }
    @Test fun aRecordedPathOutsidePublicationStoresCannotBeOpenedAsArtwork() {
        val c=ApplicationProvider.getApplicationContext<Context>();c.deleteDatabase(AmaraMemory.DATABASE_NAME)
        c.getSharedPreferences("ad_studio_library",Context.MODE_PRIVATE).edit().clear().commit()
        AmaraMemory(c).use {memory ->
            val file=File(c.cacheDir,"b".repeat(64)+".jpg").apply {writeBytes(byteArrayOf(1))}
            val gallery=AdStudioLibrary(c)
            gallery.record("7:8","not-a-publication",file,AmaraAdSpec("Example","",null,"Example Shop"),"Example caption")
            val row=gallery.list("7:8",memory).getJSONObject(0)
            assertFalse(row.getBoolean("mediaAvailable"))
            assertThrows(IllegalStateException::class.java) {gallery.file("7:8",row.getString("id"))}
        }
    }
}
