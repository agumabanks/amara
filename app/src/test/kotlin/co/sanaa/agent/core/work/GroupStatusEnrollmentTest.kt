package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.ContentHashing
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class GroupStatusEnrollmentTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun file(name:String) = File(context.noBackupFilesDir,name)
    private fun observe(scope:String): String {
        context.getSharedPreferences("terminal_shop_identity",0).edit().putString("scope",scope).commit()
        return scope
    }
    private fun approve() {
        val bytes=(ContentHashing.hash("restricted")+"\n").toByteArray()
        file("group-status-exclusions").writeBytes(bytes)
        file("group-status-follow-shop-v1").writeText(MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) })
    }

    @Test fun followsVerifiedSwitchWithoutTouchingChatHistory() {
        file("distribution-v1").writeText(ContentHashing.hash(observe("1:2")))
        assertNull(GroupStatusEnrollment.resolve(context) { observe("3:4") })
        approve()
        assertEquals("3:4",GroupStatusEnrollment.resolve(context) { "3:4" })
        assertFalse(DistributionHistory.enabled(context,"3:4"))
        assertTrue(DistributionHistory.enabled(context,"1:2"))
        assertEquals("5:6",GroupStatusEnrollment.resolve(context) { observe("5:6") })
        assertFalse(GroupStatusEnrollment.enabled(context,"3:4"))
    }

    @Test fun unavailableOrMismatchedProofCannotUseCachedScope() {
        approve()
        observe("1:2")
        assertNull(GroupStatusEnrollment.resolve(context) { error("signed out") })
        assertNull(GroupStatusEnrollment.resolve(context) { "3:4" })
        assertNull(GroupStatusEnrollment.resolve(context) { observe("") })
    }

    @Test fun invalidatedAudienceAlsoStopsOriginallyEnrolledShop() {
        file("distribution-v1").writeText(ContentHashing.hash(observe("1:2")))
        approve()
        file("group-status-exclusions").delete()
        assertFalse(GroupStatusEnrollment.enabled(context,"1:2"))
        assertTrue(DistributionHistory.enabled(context,"1:2"))
    }

    @Test fun changedAudienceOrMissingOptInStopsNewShop() {
        observe("3:4")
        assertNull(GroupStatusEnrollment.resolve(context) { "3:4" })
        approve()
        file("group-status-exclusions").writeText("")
        assertNull(GroupStatusEnrollment.resolve(context) { "3:4" })
        approve()
        file("group-status-follow-shop-v1").delete()
        assertNull(GroupStatusEnrollment.resolve(context) { "3:4" })
    }

    @Test fun previouslyObservedShopCannotPreventReadingSignedSelection() {
        file("distribution-v1").writeText(ContentHashing.hash("3:4"))
        observe("1:2")
        assertEquals("3:4",GroupStatusEnrollment.resolve(context) { observe("3:4") })
        assertNull(GroupStatusEnrollment.resolve(context) { observe("5:6") })
        assertTrue(DistributionHistory.enabled(context,"3:4"))
        assertFalse(DistributionHistory.enabled(context,"5:6"))
    }
}
