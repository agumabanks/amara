package co.sanaa.agent.core.shorts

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
class YouTubeContentHistoryTest {
    private lateinit var context:Context
    // Synthetic codec tests persistence/failure contracts, not Android Keystore cryptography.
    private val codec=object:SecretCodec {
        override fun encrypt(alias:String,plaintext:CharArray)=Base64.getEncoder().encodeToString(String(plaintext).toByteArray()) to "synthetic-iv"
        override fun decrypt(alias:String,blob:String,iv:String)=String(Base64.getDecoder().decode(blob)).toCharArray()
        override fun deleteAlias(alias:String) {}
    }
    @Before fun setup() { context=ApplicationProvider.getApplicationContext();context.getSharedPreferences("youtube_content_history",0).edit().clear().commit() }
    private fun history()=YouTubeContentHistory(context,codec)
    @Test fun exactAndUnicodeEquivalentCopyAreDuplicates() {
        assertTrue(YouTubeContentHistory.nearDuplicate("Village REPAIRS","Ｖｉｌｌａｇｅ repairs!"))
        assertTrue(YouTubeContentHistory.nearDuplicate("A","a"))
        assertFalse(YouTubeContentHistory.nearDuplicate("A","B"))
        assertTrue(YouTubeContentHistory.nearDuplicate("Repair your bicycle at our workshop today","Repair your bicycle at our workshop today!"))
        assertFalse(YouTubeContentHistory.nearDuplicate("Fresh meals for your family","Book a vehicle service this week"))
    }
    @Test fun eitherSurfaceCanBlockAndAccountHistorySurvivesReopen() {
        assertTrue(history().reserve("@shop","one","Bicycle care","Book a bicycle repair with our workshop"))
        assertFalse(history().reserve("@shop","two","Bicycle care","Completely different offer description"))
        assertFalse(history().reserve("@shop","three","Different headline","Book a bicycle repair with our workshop"))
        assertTrue(history().reserve("@other","two","Bicycle care","Book a bicycle repair with our workshop"))
    }
    @Test fun sameWorkKeyRequiresExactUnchangedCopy() {
        assertTrue(history().reserve("@shop","one","Bicycle care","Book a repair"))
        assertTrue(history().reserve("@SHOP","one","Bicycle care","Book a repair"))
        assertFalse(history().reserve("@shop","one","Changed headline","Book a repair"))
    }
    @Test fun malformedHistoryCannotAdmitNewContent() {
        val prefs=context.getSharedPreferences("youtube_content_history",0)
        history().reserve("@shop","one","Bicycle care","Book a repair")
        val key=prefs.all.keys.single();prefs.edit().putString(key,"{}").commit()
        assertThrows(Exception::class.java) { history().reserve("@shop","two","New title","Different description") }
    }
    @Test fun missingAndOversizedCopyCannotCreateAReservation() {
        assertThrows(IllegalArgumentException::class.java) { history().reserve("@shop","one","","Details") }
        assertThrows(IllegalArgumentException::class.java) { history().reserve("@shop","one","Title","x".repeat(5001)) }
        assertTrue(context.getSharedPreferences("youtube_content_history",0).all.isEmpty())
    }
    @Test fun templatedDescriptionWithOnlyProductNameChangedIsBlocked() {
        val first="Discover our premium office printing service. Contact our shop for pricing, availability and delivery. Search Soko 24 for details."
        val second="Discover our premium office branding service. Contact our shop for pricing, availability and delivery. Search Soko 24 for details."
        assertTrue(YouTubeContentHistory.nearDuplicate(first,second))
    }
    @Test fun encryptionFailureDoesNotPretendAReservationWasStored() {
        val broken=object:SecretCodec {
            override fun encrypt(alias:String,plaintext:CharArray):Pair<String,String> = error("synthetic failure")
            override fun decrypt(alias:String,blob:String,iv:String):CharArray = error("synthetic failure")
            override fun deleteAlias(alias:String) {}
        }
        assertThrows(IllegalStateException::class.java) {
            YouTubeContentHistory(context,broken).reserve("@shop","one","Bicycle care","Book a repair")
        }
        assertTrue(context.getSharedPreferences("youtube_content_history",0).all.isEmpty())
    }

}
