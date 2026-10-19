package co.sanaa.agent.modules

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28])
class CommunityTopicsTest {
    @Test fun stampResearchUsesPublishedOfferingAndCustomerUses() {
        val context=JSONObject().put("offering_title","Self-Inking Stamp ORIGINAL Blue Ink")
        val topics=CommunityTopics.topics(context)
        assertEquals("Self-Inking Stamp ORIGINAL Blue Ink",topics.first())
        assertTrue(topics.any { it.contains("paperwork") });assertTrue(topics.any { it.contains("packaging") })
        assertFalse(topics.any { it.contains("chair") });assertTrue(topics.size>=3)
        assertTrue(CommunityTopics.topics(JSONObject()).isEmpty())
    }
    @Test fun sessionCannotBorrowAnotherAccountOrShop() {
        val context=JSONObject().put("shop_scope","708:128").put("posting_account","@sanaamedia")
            .put("listing_id","29282").put("caption","Verified source caption")
        assertTrue(CommunityTopics.scopeMatches(context,"708:128","@sanaamedia"))
        assertFalse(CommunityTopics.scopeMatches(context,"319:37","@sanaamedia"))
        assertFalse(CommunityTopics.scopeMatches(context,"708:128","@other"))
    }
    @Test fun fixedCadenceReservesPreparationTimeAndOverduePostHasPriority() {
        assertTrue(CommunityTopics.fixedImminent(true,"fixed",240001,1))
        assertTrue(CommunityTopics.fixedImminent(true,"fixed",1,240001))
        assertFalse(CommunityTopics.fixedImminent(true,"fixed",1,240002))
        assertFalse(CommunityTopics.fixedImminent(true,"fixed",240002,1))
        assertFalse(CommunityTopics.fixedImminent(false,"fixed",10,1))
        assertFalse(CommunityTopics.fixedImminent(true,"daily",10,1))
    }
    @Test fun transientResearchResumesButUncertainCommentNeverRepeats() {
        assertTrue(co.sanaa.agent.core.work.TikTokCommunityWork.canContinue("MODEL_DEFERRED",""))
        assertTrue(co.sanaa.agent.core.work.TikTokCommunityWork.canContinue("NO_RELEVANT_POST",""))
        assertFalse(co.sanaa.agent.core.work.TikTokCommunityWork.canContinue("UNCERTAIN",""))
        assertFalse(co.sanaa.agent.core.work.TikTokCommunityWork.canContinue("VERIFIED","Account changed"))
    }
    @Test fun uniformResearchIgnoresUnrelatedGenericCatalogueCopy() {
        val title="10 Branded Classic Tabards Bundle – Get Your Team Uniformed Fast"
        val topics=CommunityTopics.topics(JSONObject().put("offering_title",title)
            .put("offering_summary","Bad signage hides your business. Printing, logos and stamps."))
        assertEquals(title,topics.first())
        assertTrue(topics.drop(1).all { it.contains("uniform") || it.contains("workwear") })
        assertFalse(topics.any { it.contains("signage") || it.contains("stamps") })
    }
    @Test fun reportDesignIsNotMistakenForSignage() {
        val topics=CommunityTopics.topics(JSONObject().put("offering_title","Annual Report Design")
            .put("offering_summary","Signs and banners for all businesses"))
        assertTrue(topics.any { it.contains("report layout") })
        assertFalse(topics.any { it.contains("signage") || it.contains("retail shop displays") })
        val signs=CommunityTopics.topics(JSONObject().put("offering_title","Shop Signage Design"))
        assertTrue(signs.contains("shop signage design"))
    }
    @Test fun everyResearchQueryFitsTheActualSearchControl() {
        val title=(1..24).joinToString(" ") { "VerifiedOffering$it" }
        val topics=CommunityTopics.topics(JSONObject().put("offering_title",title))
        assertTrue(topics.size>=2)
        assertTrue(topics.all { it.isNotBlank() && it.length<=80 })
        assertEquals(title.take(80).trim(),topics.first())
    }

}
