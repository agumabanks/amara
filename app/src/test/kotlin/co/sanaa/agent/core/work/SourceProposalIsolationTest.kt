package co.sanaa.agent.core.work
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
class SourceProposalIsolationTest {
 @Test fun timedOutSourceDoesNotPreventTheNextSource()=runBlocking {
  assertNull(AmaraWorkLoop.boundedProposal(10) { delay(10_000);emptyList() })
  val item=WorkItem("next",Domain.INTERNAL,WorkKind.INTERNAL_HEALTH_CHECK,baseValueKes=1.0,urgencyHalfLifeHours=1.0,estimatedScreenSeconds=1)
  assertEquals(listOf(item),AmaraWorkLoop.boundedProposal(100) { listOf(item) })
 }
 @Test fun cancellationFromStoppingAmaraStillPropagates()=runBlocking {
  try { AmaraWorkLoop.boundedProposal(100) { throw CancellationException("owner stopped") };fail("Cancellation swallowed") }
  catch(expected:CancellationException) { assertEquals("owner stopped",expected.message) }
 }
}
