package co.sanaa.agent.modules

import java.text.Normalizer
import java.util.Locale

/** Bounded recognized-phrase containment, not complete sensitive-topic or language certification. */
internal object ProtectedInquiryPolicy {
    private val groups=linkedMapOf(
        "PROTECTED_PRIVATE_FINANCE" to listOf("private banking","wealth structuring","wealth management","family office","uhnw",
            "ultra high net worth","institutional investor","investment advice","tax planning","tax optimization",
            "banque privee","gestion de patrimoine","conseil en investissement","optimisation fiscale"),
        "PROTECTED_REAL_ESTATE" to listOf("real estate","property investment","land title","immobilier","titre foncier"),
        "PROTECTED_MEDICAL_ADVICE" to listOf("medical advice","medication dose","medicine dosage","diagnose my","prescription",
            "conseil medical","dose de medicament","diagnostic medical"),
        "PROTECTED_LEGAL_ADVICE" to listOf("legal advice","legal opinion","immigration advice","conseil juridique","avis juridique"))
    private val patterns=groups.mapValues { (_,phrases) -> phrases.map { phrase ->
        Regex("(?<![\\p{L}\\p{N}_])"+Regex.escape(phrase)+"(?![\\p{L}\\p{N}_])")
    } }
    fun isReason(reason:String):Boolean=reason in groups.keys || reason in setOf("INQUIRY_CONTENT_REQUIRES_HUMAN_REVIEW","INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW")
    fun contextReason(parts:Iterable<String?>):String? = contextReasonWithCatalogue(parts, emptyList())

    /** Scan the complete bounded catalogue without counting each offering as conversation history. */
    fun contextReasonWithCatalogue(parts:Iterable<String?>, catalogue:Iterable<String?>):String? {
        val bounded=mutableListOf<String>();var size=0;var contextCount=0;var catalogueCount=0
        fun add(part:String?, isCatalogue:Boolean):Boolean {
            if(part.isNullOrBlank()) return true
            if(part.length>16000 || size+part.length>64000) return false
            if(isCatalogue) { if(++catalogueCount>1000) return false }
            else { if(++contextCount>100) return false }
            size+=part.length;bounded+=part
            return true
        }
        for(part in parts) if(!add(part,false)) return "INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW"
        for(part in catalogue) if(!add(part,true)) return "INQUIRY_CONTEXT_REQUIRES_HUMAN_REVIEW"
        // Scan once across every boundary; no offering is silently excluded.
        val normalized=normalize(bounded.joinToString(" "))
        return patterns.entries.firstOrNull { (_,checks)->checks.any { it.containsMatchIn(normalized) } }?.key
    }
    private fun normalize(value:String)=Normalizer.normalize(value,Normalizer.Form.NFKD).replace(Regex("\\p{M}+"),"")
        .lowercase(Locale.ROOT).replace(Regex("[\\s\\p{Pd}]+")," ").trim()
    fun reason(message:String):String? {
        if(message.isBlank() || message.length>8000)return "INQUIRY_CONTENT_REQUIRES_HUMAN_REVIEW"
        val normalized=normalize(message)
        return patterns.entries.firstOrNull { (_,checks)->checks.any { it.containsMatchIn(normalized) } }?.key
    }
}
