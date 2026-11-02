package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.modules.*
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[35])
class AdStudioSettingsTest {
    private fun store():AdStudioSettings {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ad_studio",Context.MODE_PRIVATE).edit().clear().commit()
        return AdStudioSettings(context)
    }
    private fun item()=SokoListing("17","Office chair","Blue fabric.",120000,"Furniture",1,0,2,
        "https://soko24.co/chair.jpg",JSONObject().put("slug","office-chair").put("shop_scope","7:8"))
    @Test fun writesAreAtomicBusinessBoundAndRejectAStaleScreenRevision() {
        val s=store();val original=s.read("7:8");val channels=original.getJSONObject("channels")
        channels.getJSONObject("groups").put("showPrice",false)
        assertEquals(1L,s.save("7:8",0,channels).getLong("revision"))
        assertTrue(s.read("7:9").getJSONObject("channels").getJSONObject("groups").getBoolean("showPrice"))
        assertThrows(IllegalStateException::class.java) {s.save("7:8",0,channels)}
        channels.getJSONObject("status").put("templates",JSONArray())
        assertThrows(IllegalArgumentException::class.java) {s.save("7:8",1,channels)}
        assertEquals(1L,s.read("7:8").getLong("revision"))
    }
    @Test fun rotationUsesOnlyEnabledTemplatesRetainsOriginalKeyAndAvoidsImmediateRepetition() {
        val s=store();val channels=s.read("7:8").getJSONObject("channels")
        channels.getJSONObject("groups").put("templates",JSONArray(listOf("square-calm","square-split")))
        s.save("7:8",0,channels);val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val first=s.prepare("7:8","groups","a",item(),ad,"old")
        val second=s.prepare("7:8","groups","b",item(),ad,"old")
        assertNotEquals(first.ad.template,second.ad.template)
        assertEquals(first.ad.template,s.prepare("7:8","groups","a",item(),ad,"old").ad.template)
        assertTrue(first.ad.template in setOf("square-calm","square-split"))
        assertNull(s.staleReason(JSONObject().put("shop_scope","7:8").put("ad",first.ad.toJson())))
        s.save("7:8",1,channels);assertNotNull(s.staleReason(JSONObject().put("shop_scope","7:8").put("ad",first.ad.toJson())))
        assertEquals("7:8",first.ad.studio!!.getString("scope"))
    }
    @Test fun defaultsDoNotRewriteExistingArtworkOrCaptionAndPausedChannelDoesNotPrepare() {
        val s=store();val ad=AmaraAdSpec.from(item(),businessName="Example Shop")
        val default=s.prepare("7:8","groups","a",item(),ad,"Original exact caption")
        assertSame(ad,default.ad);assertEquals("Original exact caption",default.caption)
        val channels=s.read("7:8").getJSONObject("channels");channels.getJSONObject("groups").put("enabled",false)
        s.save("7:8",0,channels)
        assertThrows(AdStudioSettings.Paused::class.java) {s.prepare("7:8","groups","b",item(),ad,"original")}
    }
}
