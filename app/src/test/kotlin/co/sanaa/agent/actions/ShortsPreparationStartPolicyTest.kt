package co.sanaa.agent.actions

import org.junit.Assert.*
import org.junit.Test
class ShortsPreparationStartPolicyTest {
    private val idle=listOf("Home","Shorts","Subscriptions","You","Search")
    @Test fun recognizableIdleNavigationAllowsANewPreparation() { assertTrue(ShortsPreparationStartPolicy.safe(idle,0)) }
    @Test fun existingEditorCannotBeImportedOverOrTreatedAsOurPreparation() {
        for(label in listOf("Add details","Next","Add sound","Upload Short","Save draft","Discard","Exit editor"))
            assertFalse(label,ShortsPreparationStartPolicy.safe(idle+label,0))
        assertFalse(ShortsPreparationStartPolicy.safe(idle,1))
    }
    @Test fun activeUploadAndUncertainSurfacesStayProtected() {
        for(label in listOf("Uploading","Uploading 45%","Processing","Upload queued","Retry upload","Waiting to upload","56%"))
            assertFalse(label,ShortsPreparationStartPolicy.safe(idle+label,0))
        assertFalse(ShortsPreparationStartPolicy.safe(listOf("Home"),0))
        assertFalse(ShortsPreparationStartPolicy.safe(emptyList(),0))
    }
    @Test fun draftsListIsNotADraftEditorAndDoesNotAuthorizeOpeningIt() {
        assertTrue(ShortsPreparationStartPolicy.safe(idle+"Drafts",0))
        assertFalse(ShortsPreparationStartPolicy.safe(listOf("Drafts"),0))
    }
    @Test fun unrelatedVideoTitlesAreNotMistakenForUploadProgress() {
        assertTrue(ShortsPreparationStartPolicy.safe(idle+listOf("Food processing equipment","100% cotton shirts","20% off today"),0))
        assertFalse(ShortsPreparationStartPolicy.safe(idle+"Processing HD version",0))
    }
}
