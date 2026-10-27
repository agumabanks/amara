package co.sanaa.agent.core.business

import co.sanaa.agent.core.business.BusinessFactResolver.Source
import co.sanaa.agent.core.business.BusinessFactResolver.Use
import co.sanaa.agent.core.business.BusinessFactResolver.Classification
import co.sanaa.agent.core.business.BusinessFactResolver.Fact
import co.sanaa.agent.core.business.BusinessFactResolver.Policy
import co.sanaa.agent.core.business.BusinessFactResolver.Resolution
import org.junit.Assert.*
import org.junit.Test

class BusinessFactResolverTest {
    private val uses=setOf(Use.GENERAL_DRAFT,Use.MARKETING_DRAFT,Use.INQUIRY_DRAFT)
    private fun fact(id:String="price",value:String="UGX 1000",source:Source=Source.OWNER_PROFILE)=Fact(
        id,"business-a",2,"price",value,source,"owner-review:1",1,true,"owner",100,100,10000,
        Classification.PUBLIC,uses)
    private fun policy(vararg owners:Source)=Policy("business-a",2,mapOf("price" to owners.toSet()))
    private fun resolve(facts:List<Fact>,p:Policy=policy(Source.OWNER_PROFILE),use:Use=Use.MARKETING_DRAFT)=
        BusinessFactResolver.resolve("price",use,facts,p,1000)
    @Test fun knownFactRetainsExactProvenance() {
        val f=fact();val known=resolve(listOf(f)) as Resolution.Known
        assertEquals("UGX 1000",known.value);assertEquals(listOf(f),known.evidence)
    }
    @Test fun wrongBusinessAndOldProfileDoNotLeakIntoCurrentBusiness() {
        for(f in listOf(fact().copy(business="other"),fact().copy(profileRevision=1)))
            assertTrue(resolve(listOf(f)) is Resolution.Unknown)
    }
    @Test fun expiredRevokedUnapprovedAndFutureFactsStayUnknown() {
        for(f in listOf(fact().copy(validUntil=1000),fact().copy(validFrom=2000),fact().copy(approvedAt=2000),
            fact().copy(approvedBy=""),fact().copy(verified=false),fact().copy(sourceRef="")))
            assertTrue(resolve(listOf(f)) is Resolution.Unknown)
        assertTrue(resolve(listOf(fact()),policy(Source.OWNER_PROFILE).copy(revokedIds=setOf("price"))) is Resolution.Unknown)
    }
    @Test fun latestTextDoesNotResolveConflictingPrices() {
        val old=fact();val newer=fact("new-price","UGX 2000").copy(approvedAt=500,sourceRevision=2)
        assertTrue(resolve(listOf(old,newer)) is Resolution.Conflict)
    }
    @Test fun explicitCorrectionOfSameSourceCanSupersedeOldFact() {
        val old=fact();val corrected=fact("new-price","UGX 2000").copy(sourceRevision=2,supersedes=old.id)
        assertEquals("UGX 2000",(resolve(listOf(old,corrected)) as Resolution.Known).value)
        val unversioned=corrected.copy(sourceRevision=1)
        assertTrue(resolve(listOf(old,unversioned)) is Resolution.Conflict)
    }
    @Test fun fieldOwnershipOverridesUnauthorizedSourceWithoutNewestWins() {
        val signed=fact("catalogue","UGX 1500",Source.SIGNED_CATALOGUE)
        val owner=fact("owner","UGX 2000")
        assertEquals("UGX 1500",(resolve(listOf(signed,owner),policy(Source.SIGNED_CATALOGUE)) as Resolution.Known).value)
        assertTrue(resolve(listOf(signed,owner),policy(Source.SIGNED_CATALOGUE,Source.OWNER_PROFILE)) is Resolution.Conflict)
    }
    @Test fun modelHypothesisAndRestrictedFactNeverBecomePublicKnowledge() {
        assertTrue(resolve(listOf(fact(source=Source.MODEL_HYPOTHESIS)),policy(Source.MODEL_HYPOTHESIS)) is Resolution.Unknown)
        assertTrue(resolve(listOf(fact().copy(classification=Classification.RESTRICTED))) is Resolution.Unknown)
        assertTrue(resolve(listOf(fact().copy(allowedUses=setOf(Use.INQUIRY_DRAFT)))) is Resolution.Unknown)
    }
    @Test fun customerObservationIsConversationBoundAndCannotBecomeMarketingFact() {
        val customer=fact(source=Source.CUSTOMER_OBSERVATION).copy(classification=Classification.CONVERSATION_PRIVATE,conversation="client-a")
        val p=policy(Source.CUSTOMER_OBSERVATION).copy(conversation="client-a",customerContextConsented=true)
        assertTrue(resolve(listOf(customer),p,Use.INQUIRY_DRAFT) is Resolution.Known)
        assertTrue(resolve(listOf(customer),p,Use.MARKETING_DRAFT) is Resolution.Unknown)
        assertTrue(resolve(listOf(customer),p.copy(conversation="client-b"),Use.INQUIRY_DRAFT) is Resolution.Unknown)
        assertTrue(resolve(listOf(customer),p.copy(customerContextConsented=false),Use.INQUIRY_DRAFT) is Resolution.Unknown)
        assertTrue(resolve(listOf(customer.copy(classification=Classification.PUBLIC)),p) is Resolution.Unknown)
    }
    @Test fun noFieldAuthorityCannotBeReplacedBySelfDeclaredSource() {
        assertTrue(resolve(listOf(fact()),Policy("business-a",2,emptyMap())) is Resolution.Unknown)
    }
}
