package co.sanaa.agent.actions
import org.junit.Assert.*
import org.junit.Test
class TerminalReadNavigationTest {
    @Test fun capturedCashSummaryOnlyPermitsSellNavigation() {
        val labels=listOf("Shifts & Cash","Cash in","Cash out","End shift & count cash","Sell","Today","Alerts","Me")
        assertTrue(TerminalReadNavigation.canReturnToSell("com.soko24.soko_seller_terminal",labels))
        assertFalse(TerminalReadNavigation.canReturnToSell("other.app",labels))
        assertFalse(TerminalReadNavigation.canReturnToSell("com.soko24.soko_seller_terminal",labels-"Sell"))
        assertFalse(TerminalReadNavigation.canReturnToSell("com.soko24.soko_seller_terminal",listOf("Cash in","Sell")))
    }

    @Test fun opensServicesFromTheCurrentTerminalTabBar() {
        val terminal = "com.soko24.soko_seller_terminal"
        val labels = listOf("Point of Sale", "Sell", "Today", "Create or open a seller tool", "Me")
        assertEquals("Me", TerminalReadNavigation.servicesMenuLabel(terminal, labels))
        assertEquals("More", TerminalReadNavigation.servicesMenuLabel(terminal, listOf("Point of Sale", "More")))
        assertEquals("More", TerminalReadNavigation.servicesMenuLabel("other.app", labels))
    }

    @Test fun returnsFromTheCapturedServicesManagerAndMeMenu() {
        val terminal = "com.soko24.soko_seller_terminal"
        val tabs = listOf("Sell", "Today", "Create or open a seller tool", "Me")
        val services = tabs + listOf("Services", "Tour service controls")
        assertTrue(TerminalReadNavigation.canReturnToSell(terminal, services))
        assertTrue(TerminalReadNavigation.canReturnToSell(terminal, tabs + "Customize Me"))
        assertFalse(TerminalReadNavigation.canReturnToSell(terminal, services - "Tour service controls"))
        assertFalse(TerminalReadNavigation.canReturnToSell(terminal, services + "Verification code"))
    }
}
