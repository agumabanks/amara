package co.sanaa.agent.core

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class OwnerGroupRestartRequestTest {
    @Test fun resetRequestIdentityAndCreativeExclusionsSurviveRestart() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("owner_group_campaign_restarts",0).edit().clear().commit()
        val effects=listOf(SideEffectTransaction("old",CapabilityIds.BROADCAST_GROUP_WHATSAPP,
            "Group","old-content",null,SideEffectState.UNCERTAIN,100,150,"Unknown"))
        OwnerGroupCampaignRestart(context).authorize("group","scope",effects,setOf("old-product"),setOf("old-caption"),200,"batch-1")
        val restored=OwnerGroupCampaignRestart(context).latest("group")!!
        assertEquals("batch-1",restored.requestKey)
        assertTrue(OwnerGroupCampaignRestart.permits(restored,"group","scope",200,effects.single()))
        assertFalse(OwnerGroupCampaignRestart.permits(restored,"group","scope",200,effects.single().copy(createdAt=201)))
        val newer=OwnerGroupCampaignRestart(context).authorize("group","scope",emptyList(),emptySet(),emptySet(),300,"batch-2")
        assertEquals(setOf("old-product"),newer.excludedListings)
        assertEquals(setOf("old-caption"),newer.excludedCaptions)
        assertFalse(OwnerGroupCampaignRestart.permits(newer,"group","scope",300,effects.single()))
        assertEquals(SideEffectState.UNCERTAIN,effects.single().state)
    }
}
