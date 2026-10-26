package co.sanaa.agent.core.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OwnerBlockerRetirementTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    @Before fun reset() {
        context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("resolved_work_blockers", Context.MODE_PRIVATE).edit().clear().commit()
    }
    private fun row(key: String, failure: String="UNKNOWN", category: String="GENERIC", at: Long=100, global: Boolean=false) {
        val value=JSONObject().put("task","Old task").put("reason","Old unfinished work")
            .put("failure_class",failure).put("category",category).put("observedAt",at).put("global",global)
        context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE).edit().putString(key,value.toString()).commit()
    }
    @Test fun oldUnknownNoticeArchivesWithoutClaimingDeliveryOrRepair() {
        row("failure:old-scope")
        assertEquals(1,WorkBlockers(context).retireOwnerBacklog(200,emptySet()))
        assertTrue(WorkBlockers(context).rows().isEmpty())
        val evidence=WorkBlockers(context).resolved().single()["evidence"].toString()
        assertTrue(evidence.contains("No delivery, repair, or permission change"))
        assertEquals(0,WorkBlockers(context).retireOwnerBacklog(200,emptySet()))
    }
    @Test fun runningWorkNewFailureAndDeviceHoldRemainVisible() {
        row("failure:active-scope");row("failure:new-scope",at=201)
        row("device:battery",global=true);row("failure:global-scope",global=true)
        assertEquals(0,WorkBlockers(context).retireOwnerBacklog(200,setOf("active-scope")))
        assertEquals(4,WorkBlockers(context).rows().size)
    }
    @Test fun legacyUnknownSecurityNoticeCannotBeRetired() {
        row("failure:warning")
        val prefs=context.getSharedPreferences("work_blockers", Context.MODE_PRIVATE)
        val data=JSONObject(prefs.getString("failure:warning","{}")!!).put("reason","Account warning: suspicious activity")
        prefs.edit().putString("failure:warning",data.toString()).commit()
        row("failure:otp")
        val otp=JSONObject(prefs.getString("failure:otp","{}")!!).put("reason","Enter verification code")
        prefs.edit().putString("failure:otp",otp.toString()).commit()
        assertEquals(0,WorkBlockers(context).retireOwnerBacklog(200,emptySet()))
        assertEquals(2,WorkBlockers(context).rows().size)
    }
    @Test fun oldUncertainGroupNoticeCanCloseWhilePolicyPermissionsRemain() {
        row("failure:uncertain",failure="POLICY_BLOCKED",category="GROUP_RECOVERY_UNRESOLVED")
        assertEquals(1,WorkBlockers(context).retireOwnerBacklog(200,emptySet()))
    }
    @Test fun whatsAppCleanupPreservesOtherModulesAndLiveSafeguards() {
        row("failure:WA_BROADCAST:old")
        row("failure:TIKTOK_POST_PUBLISH:old")
        row("failure:WA_REPLY_INBOUND:permission",failure="PERMISSION_DENIED")
        row("failure:WA_REPLY_INBOUND:fresh",at=300)
        assertEquals(1,WorkBlockers(context).retireOwnerBacklog(200,emptySet(),whatsAppOnly=true))
        assertEquals(3,WorkBlockers(context).rows().size)
    }
    @Test fun permissionAndDeviceWarningsCannotBeArchivedAsOldWork() {
        row("failure:permission",failure="POLICY_BLOCKED",category="GROUP_PERMISSION_DENIED")
        row("failure:device",failure="UI_MISMATCH",category="DEVICE_NOT_READY")
        row("failure:policy",failure="POLICY_BLOCKED")
        row("failure:reader",failure="UI_MISMATCH")
        assertEquals(1,WorkBlockers(context).retireOwnerBacklog(200,emptySet()))
        assertEquals(3,WorkBlockers(context).rows().size)
    }
}
