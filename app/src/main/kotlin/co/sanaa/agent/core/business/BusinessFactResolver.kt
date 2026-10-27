package co.sanaa.agent.core.business

/** Data authority only. A known fact never grants a contact, publication or spending permission. */
internal object BusinessFactResolver {
    enum class Source { OWNER_PROFILE, OWNER_DOCUMENT, SIGNED_CATALOGUE, CUSTOMER_OBSERVATION, MODEL_HYPOTHESIS }
    enum class Use { GENERAL_DRAFT, MARKETING_DRAFT, INQUIRY_DRAFT }
    enum class Classification { PUBLIC, CONVERSATION_PRIVATE, RESTRICTED }
    data class Fact(
        val id: String, val business: String, val profileRevision: Int, val field: String, val value: String,
        val source: Source, val sourceRef: String, val sourceRevision: Int, val verified: Boolean,
        val approvedBy: String, val approvedAt: Long, val validFrom: Long, val validUntil: Long,
        val classification: Classification, val allowedUses: Set<Use>,
        val conversation: String = "", val supersedes: String? = null,
    )
    /** Supplied by trusted setup/contract code, never parsed from model/customer output. */
    data class Policy(
        val business: String, val profileRevision: Int, val owners: Map<String, Set<Source>>,
        val revokedIds: Set<String> = emptySet(), val conversation: String = "",
        val customerContextConsented: Boolean = false,
    )
    sealed class Resolution {
        data class Known(val value: String, val evidence: List<Fact>): Resolution()
        data class Unknown(val reason: String): Resolution()
        data class Conflict(val evidence: List<Fact>): Resolution()
    }
    fun resolve(field: String, use: Use, facts: List<Fact>, policy: Policy, now: Long): Resolution {
        if(policy.business.isBlank() || policy.profileRevision<=0 || now<=0) return Resolution.Unknown("INVALID_CONTEXT")
        val owners = policy.owners[field].orEmpty()
        if(owners.isEmpty()) return Resolution.Unknown("NO_FIELD_AUTHORITY")
        val matching = facts.filter { it.business==policy.business && it.profileRevision==policy.profileRevision && it.field==field }
        if(matching.isEmpty()) return Resolution.Unknown("MISSING_CURRENT_SCOPED_FACT")
        val eligible=matching.filter { fact ->
            fact.id.isNotBlank() && fact.id !in policy.revokedIds && fact.verified &&
                fact.source in owners && fact.source != Source.MODEL_HYPOTHESIS &&
                fact.sourceRef.isNotBlank() && fact.sourceRevision>0 &&
                fact.value.isNotBlank() && fact.value.length<=32000 &&
                fact.approvedBy.isNotBlank() && fact.approvedAt in 1..now &&
                fact.validFrom in 1..now && fact.validUntil>now && fact.validUntil>fact.validFrom &&
                use in fact.allowedUses && when(fact.classification) {
                    Classification.RESTRICTED -> false
                    Classification.PUBLIC -> fact.source != Source.CUSTOMER_OBSERVATION
                    Classification.CONVERSATION_PRIVATE -> fact.source==Source.CUSTOMER_OBSERVATION &&
                        use==Use.INQUIRY_DRAFT && policy.customerContextConsented &&
                        fact.conversation.isNotBlank() && fact.conversation==policy.conversation
                }
        }
        if(eligible.isEmpty()) return Resolution.Unknown("NO_VALID_AUTHORIZED_FACT")
        // Corrections must explicitly supersede the same source/field, with a greater revision.
        // A later timestamp alone never resolves disagreement.
        val active=eligible.filter { prior -> eligible.none { next ->
            next.supersedes==prior.id && next.source==prior.source && next.sourceRevision>prior.sourceRevision
        } }
        if(active.isEmpty()) return Resolution.Unknown("INVALID_CORRECTION_CHAIN")
        val values=active.map { it.value.trim() }.distinct()
        return if(values.size==1) Resolution.Known(values.single(),active.toList()) else Resolution.Conflict(active.toList())
    }
}
