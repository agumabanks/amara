package co.sanaa.agent.core.shorts

import co.sanaa.agent.core.TerminalShopIdentity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class YouTubePreparationIdentityTest {
    private val now=1000L
    private fun identity(remaining:Long)=TerminalShopIdentity(1,2,"fixture",now+remaining,"unused synthetic assertion")
    @Test fun observedOppo32SecondLeaseMustRenewBeforeImport() = runBlocking {
        var remaining=32L;var reads=0;var reopens=0
        assertTrue(TerminalShopIdentity.hasRemainingLifetime(identity(remaining),30,now))
        assertFalse(TerminalShopIdentity.hasRemainingLifetime(identity(remaining),YouTubePreparationIdentity.MINIMUM_REMAINING_SECONDS,now))
        val scope=YouTubePreparationIdentity.ensure("1:2",{
            reads++;val proof=identity(remaining)
            check(TerminalShopIdentity.hasRemainingLifetime(proof,YouTubePreparationIdentity.MINIMUM_REMAINING_SECONDS,now))
            proof.scope
        },{reopens++;remaining=179;true},{})
        assertEquals("1:2",scope);assertEquals(2,reads);assertEquals(1,reopens)
    }
    @Test fun sufficientlyFreshSameShopDoesNotReopenTerminal() = runBlocking {
        val proof=identity(179)
        assertEquals("1:2",YouTubePreparationIdentity.ensure("1:2",{
            check(TerminalShopIdentity.hasRemainingLifetime(proof,YouTubePreparationIdentity.MINIMUM_REMAINING_SECONDS,now));proof.scope
        },{error("No recovery needed")},{}))
    }
    @Test fun differentFreshShopIsNeverSubstituted() = runBlocking {
        try {YouTubePreparationIdentity.ensure("1:2",{"9:9"},{error("Cannot choose a shop")},{});fail()}
        catch(error:IllegalStateException) {assertTrue(error.message.orEmpty().contains("shop changed"))}
    }
    @Test fun failedRenewalHoldsInsteadOfUsingTheOldStillBarelyValidProof() = runBlocking {
        var reads=0;var reopens=0
        try {YouTubePreparationIdentity.ensure("1:2",{reads++;error("Too little remaining lifetime")},{reopens++;false},{});fail()}
        catch(_:IllegalStateException) { }
        assertEquals(1,reads);assertEquals(1,reopens)
    }
    @Test fun cancellationCannotBecomeRecoveryOrImportPermission() = runBlocking {
        var reopens=0
        try {YouTubePreparationIdentity.ensure("1:2",{throw kotlinx.coroutines.CancellationException("owner stopped")},{reopens++;true},{});fail()}
        catch(_:kotlinx.coroutines.CancellationException) { }
        assertEquals(0,reopens)
    }
    @Test fun ownerStopDuringTheReadInvalidatesAnOtherwiseFreshScope() = runBlocking {
        var permitted=true
        try {YouTubePreparationIdentity.ensure("1:2",{permitted=false;"1:2"},{error("No recovery")},{},{permitted});fail()}
        catch(error:IllegalStateException) {assertTrue(error.message.orEmpty().contains("owner"))}
    }
}
