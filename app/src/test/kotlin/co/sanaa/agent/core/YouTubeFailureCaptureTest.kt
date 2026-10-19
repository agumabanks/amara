package co.sanaa.agent.core
import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
@org.robolectric.annotation.Config(sdk=[34])
@RunWith(RobolectricTestRunner::class)
class YouTubeFailureCaptureTest {
    private val context get()=ApplicationProvider.getApplicationContext<Context>()
    @Test fun disabledByDefaultAndWrongAppNeverCaptured() {
        context.getSharedPreferences("publication_diagnostics",0).edit().clear().commit()
        val capture=YouTubeFailureCapture(context);assertFalse(capture.enabled());assertFalse(capture.capture("key","@fixture",null))
        capture.setEnabled(true);val node=AccessibilityNodeInfo.obtain();node.packageName="com.whatsapp"
        assertFalse(capture.capture("key","@fixture",node));capture.setEnabled(false)
    }
    @Test fun editableSecretsAreNotWrittenAndRetentionIsBounded() {
        val dir=File(context.filesDir,"youtube-verification-failures");dir.deleteRecursively()
        val capture=YouTubeFailureCapture(context);capture.setEnabled(true)
        val node=AccessibilityNodeInfo.obtain();node.packageName="com.google.android.youtube";node.isEditable=true;node.text="private editable secret"
        assertTrue(capture.capture("key","@fixture",node,1000))
        assertFalse(dir.listFiles()!!.single().readText().contains("private editable secret"))
        repeat(25) {capture.capture("key-$it","@fixture",node,2000+it.toLong())};assertTrue(dir.listFiles()!!.size<=20)
        capture.setEnabled(false)
    }
}
