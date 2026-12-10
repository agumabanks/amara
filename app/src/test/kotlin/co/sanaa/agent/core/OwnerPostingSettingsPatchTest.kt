package co.sanaa.agent.core

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OwnerPostingSettingsPatchTest {
    @Test fun PostingModulesAndHigherCeilingCanBeChangedWithoutIdentityFields() {
        assertEquals(mapOf("whatsAppEnabled" to true,"tikTokDailyCap" to 60),
            OwnerPostingSettingsPatch.values(JSONObject().put("whatsAppEnabled",true).put("tikTokDailyCap",60)))
        assertEquals(false,OwnerPostingSettingsPatch.values(JSONObject().put("youtubeMadeForKids",false))["youtubeMadeForKids"])
    }
    @Test fun InvalidPatchIsRejectedBeforeAnySettingCanBeApplied() {
        for(j in listOf(JSONObject(),JSONObject().put("whatsAppEnabled",true).put("tikTokDailyCap",145),
            JSONObject().put("whatsAppEnabled","true"),JSONObject().put("tikTokDailyCap",60.5),
            JSONObject().put("youtubeChannel","@unobserved"),JSONObject().put("contactPermissionsJson","[]"),
            JSONObject().put("tikTokIntervalMinutes",10),JSONObject().put("adPublishingHold",false),
            JSONObject().put("quietHoursStart","00:00"))) {
            assertTrue(runCatching{OwnerPostingSettingsPatch.values(j)}.isFailure)
        }
    }
}
