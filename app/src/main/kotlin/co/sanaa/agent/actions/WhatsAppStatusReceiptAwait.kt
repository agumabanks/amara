package co.sanaa.agent.actions

import co.sanaa.agent.core.VerificationEvidence

/** Observation only. Late publication may require reopening My status after upload settles. */
internal object WhatsAppStatusReceiptAwait {
    suspend fun await(open:suspend ()->Boolean,observe:()->VerificationEvidence,
        expand:suspend ()->Boolean,settle:suspend ()->Unit,
        now:()->Long={android.os.SystemClock.elapsedRealtime()},timeoutMs:Long=60_000L):VerificationEvidence {
        require(timeoutMs in 1L..60_000L)
        val deadline=now()+timeoutMs
        var opened=false;var expanded=false
        var evidence=VerificationEvidence.impossible("Published owner Status is not observable yet")
        while(now()<deadline) {
            if(!opened)opened=open()
            if(opened) {
                evidence=observe()
                if(evidence.verified)return evidence
                if(!expanded) {
                    expanded=expand()
                    evidence=observe()
                    if(evidence.verified)return evidence
                }
            }
            settle()
        }
        return evidence
    }
}
