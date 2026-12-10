package co.sanaa.agent.core.market
import org.junit.Assert.*
import org.junit.Test
class MarketResearchPlanTest {
    @Test fun gapsAreBoundedAndFailuresRotateRatherThanMonopolizeTheCatalogue() {
        val rows=listOf(MarketResearchPlan.Candidate("full","Printer",3,0),MarketResearchPlan.Candidate("failed","Chair",0,100),MarketResearchPlan.Candidate("fresh","Desk",0,0))
        assertEquals(listOf("fresh","failed"),MarketResearchPlan.select(rows,10).map { it.id })
        assertEquals(listOf("failed","fresh"),MarketResearchPlan.select(rows.map { if(it.id=="fresh") it.copy(lastAttemptAt=200) else it }).map { it.id })
        assertEquals(120,MarketResearchPlan.query("Detailed product title ".repeat(20)).length)
    }
}
