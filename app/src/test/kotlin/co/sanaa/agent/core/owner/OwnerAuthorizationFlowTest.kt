package co.sanaa.agent.core.owner

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import co.sanaa.agent.core.ContentHashing
import io.flutter.plugin.common.MethodChannel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[28])
class OwnerAuthorizationFlowTest {
    @Test fun requestCodesRemainUniqueAcrossCoordinatorRecreationAndRefuseExhaustion() {
        val c=ApplicationProvider.getApplicationContext<Context>()
        c.getSharedPreferences("owner_authorization_codes",0).edit().clear().commit()
        assertEquals(32000,OwnerAuthorizationFlow.allocateCode(c))
        assertEquals(32001,OwnerAuthorizationFlow.allocateCode(c))
        c.getSharedPreferences("owner_authorization_codes",0).edit().putInt("next",65001).commit()
        assertThrows(IllegalStateException::class.java) { OwnerAuthorizationFlow.allocateCode(c) }
    }
    @Test fun noSecureDeviceNeverFallsBackToAnApprovedBoolean() {
        val controller=Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val flow=OwnerAuthorizationFlow(controller.get())
            var code="";var executed=false
            flow.request(OwnerActionChallenge.Request(OwnerActionChallenge.Purpose.DELETE_BUSINESS_DRAFT,
                "business",1,ContentHashing.hash("test")),"Delete draft",object:MethodChannel.Result {
                override fun success(result:Any?) { fail("must not authorize") }
                override fun error(errorCode:String,errorMessage:String?,errorDetails:Any?) { code=errorCode }
                override fun notImplemented() { fail("unexpected") }
            }) { executed=true;null }
            assertEquals("OWNER_AUTH_UNAVAILABLE",code);assertFalse(executed)
            assertFalse(flow.onActivityResult(32000,Activity.RESULT_OK))
            flow.close()
        } finally { controller.pause().stop().destroy() }
    }
}
