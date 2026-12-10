package co.sanaa.agent.modules

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SokoEditApprovalGuardTest {
    private fun before(field:String,value:String,scope:String="708:128")=
        JSONObject().put(field,value).put("shop_scope",scope).toString()
    @Test fun changedSellerFieldRejectsOldApproval() {
        assertNotNull(SokoEditApprovalGuard.blocker(before("Selling Price","100000"),"price","120000","708:128"))
        assertNull(SokoEditApprovalGuard.blocker(before("Selling Price","100000"),"price","100,000.00","708:128"))
    }
    @Test fun exactStockAndEmptyDescriptionAreValidObservations() {
        assertNull(SokoEditApprovalGuard.blocker(before("Stock Qty","0"),"stock","0","708:128"))
        assertNull(SokoEditApprovalGuard.blocker(before("Product Description",""),"description","","708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker(before("Product Description",""),"description",null,"708:128"))
    }
    @Test fun legacyAndOtherShopApprovalsReject() {
        assertNotNull(SokoEditApprovalGuard.blocker(JSONObject().put("price","100").toString(),"price","100","708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker(before("price","100","319:37"),"price","100","708:128"))
    }
    @Test fun unknownAndAmbiguousFieldsNeverGuess() {
        assertNull(SokoEditApprovalGuard.observed(mapOf("Selling Price" to "100"),"pr"))
        assertNull(SokoEditApprovalGuard.observed(mapOf("Selling Price" to "100","price" to "200"),"price"))
        assertNotNull(SokoEditApprovalGuard.blocker(before("price","100"),"description","100","708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker("invalid","price","100","708:128"))
    }
    @Test fun sellerTextCorrectionsRejectEvenWhenPriceUnchanged() {
        assertNotNull(SokoEditApprovalGuard.blocker(before("description","Old scope"),"description","New scope","708:128"))
        assertNull(SokoEditApprovalGuard.blocker(before("description","Same\r\ntext"),"description","Same\ntext ","708:128"))
    }
}
