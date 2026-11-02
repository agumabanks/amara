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
