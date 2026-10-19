package co.sanaa.agent.modules

import co.sanaa.agent.api.SokoListing
import co.sanaa.agent.core.ApprovalRequest
import co.sanaa.agent.core.CapabilityIds
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SokoEditProposalTest {
    private fun listing(scope:String="708:128",type:String="PRODUCT")=SokoListing("1","Printer","Original description",99000,
        "Printers",0,0,1,null,JSONObject().put("shop_scope",scope).put("offering_type",type).put("type",type))
    private fun approval(cap:String,after:String)=ApprovalRequest(1,cap,"Printer","Draft","{}",after,"LOW_IMPACT_CHANGE","PENDING",Long.MAX_VALUE)
    @Test fun researchDraftIsExecutableOneFieldWithExactOriginalAndShop() {
        val fields=SokoEditProposal.prepare(listing(),"description","Clear new description")!!
        assertEquals("Original description",JSONObject(fields.before).getString("Product Description"))
        assertEquals("708:128",JSONObject(fields.before).getString("shop_scope"))
        assertEquals("1",JSONObject(fields.before).getString("listing_id"))
        assertNull(SokoEditProposal.executionBlocker(approval(CapabilityIds.APPLY_SOKO_EDIT,fields.after)))
    }
    @Test fun noUnboundServiceOrInventedPriceStockApproval() {
        assertNull(SokoEditProposal.prepare(listing(""),"description","New"))
        assertNull(SokoEditProposal.prepare(listing(type="SERVICE"),"description","New"))
        assertNull(SokoEditProposal.prepare(listing(),"price","100"))
        assertNull(SokoEditProposal.prepare(listing(),"stock","10"))
    }
    @Test fun reviewOnlyAndMultiFieldDraftCannotBeConsumedAsAnEdit() {
        assertNotNull(SokoEditProposal.executionBlocker(approval("edit_soko_listing_text","{}")))
        val multiple=JSONObject().put("Product Name","New name").put("Product Description","New description").put("shop_scope","708:128")
        assertNotNull(SokoEditProposal.executionBlocker(approval(CapabilityIds.APPLY_SOKO_EDIT,multiple.toString())))
        assertNotNull(SokoEditProposal.executionBlocker(approval(CapabilityIds.APPLY_SOKO_EDIT,"invalid")))
    }
}
