package co.sanaa.agent.core.owner

import android.content.Context
import android.content.Intent
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.SecretCodec
import co.sanaa.agent.core.shorts.YouTubePolicyStore
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class OwnerPolicyEvidenceTest {
    private lateinit var context:Context
    private val hash="a".repeat(64)
    private val codec=object:SecretCodec {
        override fun encrypt(alias:String,plaintext:CharArray)=Base64.getEncoder().encodeToString(String(plaintext).toByteArray()) to "synthetic"
        override fun decrypt(alias:String,blob:String,iv:String)=String(Base64.getDecoder().decode(blob)).toCharArray()
        override fun deleteAlias(alias:String) {}
    }
    @Before fun setup() {
        context=ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("youtube_policy_v1",0).edit().clear().commit()
        OwnerEvidenceAccess.close();OwnerEvidenceAccess.consume(null,"",0)
    }
    @Test fun ticketIsBoundExpiringAndSingleUse() {
        val tickets=OwnerEvidenceTickets()
        val ticket=tickets.issue(hash,100)
        assertFalse(tickets.consume(ticket,"b".repeat(64),101))
        assertFalse(tickets.consume(ticket,hash,102))
        val expired=tickets.issue(hash,100)
        assertFalse(tickets.consume(expired,hash,120100))
        val rollback=tickets.issue(hash,100)
        assertFalse(tickets.consume(rollback,hash,99))
        val good=tickets.issue(hash,100)
        assertTrue(tickets.consume(good,hash,101))
        assertTrue(tickets.showing());assertTrue(tickets.crossed(100))
        assertFalse(tickets.consume(good,hash,102))
        tickets.close();assertFalse(tickets.showing())
        assertTrue(tickets.crossed(100))
    }
    @Test fun viewerRefusesUnauthenticatedLaunchAndSetsSecureWindow() {
        val activity=Robolectric.buildActivity(PolicyEvidenceActivity::class.java).create().get()
        assertTrue(activity.isFinishing)
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        assertFalse(OwnerEvidenceAccess.showing())
    }
    @Test fun cancelledViewerLaunchCannotReleaseUnknownPolicy() {
        val store=YouTubePolicyStore(context,codec,AtomicBoolean(false))
        val token=OwnerEvidenceAccess.issue(store.evidence().fingerprint)
        val controller=Robolectric.buildActivity(PolicyEvidenceActivity::class.java,
            Intent(context,PolicyEvidenceActivity::class.java).putExtra("ticket",token)).create()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        // Coroutine I/O admission is asynchronous; ticket privacy itself is tested above.
        controller.destroy()
        assertEquals(YouTubePolicyStore.State.UNKNOWN,store.state())
        assertTrue(OwnerActionChallenge.protectedLabels("co.sanaa.agent",listOf("Amara policy evidence — owner only")))
    }
    @Test fun onlyBoundedCanonicalPrivateScreenshotCanBeOpened() {
        val root=File(context.filesDir,"evidence/screenshots").apply { mkdirs() }
        val good=File(root,"synthetic.png").apply { writeBytes(byteArrayOf(1,2,3)) }
        assertEquals(good.canonicalFile,PolicyEvidenceActivity.safeScreenshot(context.filesDir,good.path))
        val outside=File(context.filesDir,"outside.png").apply { writeBytes(byteArrayOf(1)) }
        assertNull(PolicyEvidenceActivity.safeScreenshot(context.filesDir,outside.path))
        assertNull(PolicyEvidenceActivity.safeScreenshot(context.filesDir,File(root,"missing").path))
        assertNull(PolicyEvidenceActivity.safeScreenshot(context.filesDir,null))
        val link=File(root,"link.png");link.delete()
        java.nio.file.Files.createSymbolicLink(link.toPath(),good.toPath())
        assertNull(PolicyEvidenceActivity.safeScreenshot(context.filesDir,link.path))
    }
    @Test fun evidenceRetainsExactTextAndFingerprintChangesWithScreenshotBytes() {
        val store=YouTubePolicyStore(context,codec,AtomicBoolean(false))
        store.latch("Community Guidelines WARNING\nExact synthetic notice")
        val first=store.evidence()
        assertEquals("Community Guidelines WARNING\nExact synthetic notice",first.text)
        val file=File(context.filesDir,"evidence/screenshots/notice.png").apply { parentFile!!.mkdirs();writeBytes(byteArrayOf(1,2,3)) }
        store.retainScreenshot(file.path,null)
        val second=store.evidence();assertNotEquals(first.fingerprint,second.fingerprint)
        file.writeBytes(byteArrayOf(3,2,1))
        assertNotEquals(second.fingerprint,store.evidence().fingerprint)
        assertEquals(YouTubePolicyStore.State.DETECTED,store.state())
    }
    @Test fun corruptNoticeIsUncertainWithoutInventedTextOrRelease() {
        val store=YouTubePolicyStore(context,codec,AtomicBoolean(false));store.latch("Synthetic notice")
        context.getSharedPreferences("youtube_policy_v1",0).edit().putString("notice","!").commit()
        val evidence=store.evidence();assertNull(evidence.text);assertTrue(evidence.evidenceUnavailable)
        assertEquals(YouTubePolicyStore.State.DETECTED,store.state())
    }
}
