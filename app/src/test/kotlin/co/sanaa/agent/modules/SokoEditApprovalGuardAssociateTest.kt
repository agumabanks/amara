package co.sanaa.agent.modules

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SokoEditApprovalGuardAssociateTest {

    private fun before(field: String, value: String, scope: String = "708:128") =
        JSONObject().put(field, value).put("shop_scope", scope).toString()

    @Test fun malformedBeforeJsonRejects() {
        assertNotNull(SokoEditApprovalGuard.blocker("not json at all", "price", "100", "708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker("{invalid", "price", "100", "708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker("", "price", "100", "708:128"))
    }

    @Test fun duplicateCanonicalOriginalKeysReject() {
        val json = JSONObject()
            .put("price", "100")
            .put("Selling Price", "200")
            .put("shop_scope", "708:128")
            .toString()
        assertNotNull(SokoEditApprovalGuard.blocker(json, "price", "100", "708:128"))
    }

    @Test fun renamedProductOriginalFieldMatchesOnlyExactName() {
        assertNull(SokoEditApprovalGuard.blocker(before("Product Name", "Old Name"), "Product Name", "Old Name", "708:128"))
        assertNull(SokoEditApprovalGuard.blocker(before("Product Name", "Old Name"), "name", "Old Name", "708:128"))
        assertNotNull(SokoEditApprovalGuard.blocker(before("Product Name", "Old Name"), "price", "Old Name", "708:128"))
    }

    @Test fun originalNullJsonValueRejectsSafely() {
        val json = JSONObject()
            .put("Selling Price", JSONObject.NULL)
            .put("shop_scope", "708:128")
            .toString()
        val result = SokoEditApprovalGuard.blocker(json, "price", "100", "708:128")
        assertNotNull(result)
    }
}
